package offline;

import com.google.gson.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.CheckClassAdapter;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import static org.objectweb.asm.Opcodes.*;

/** Offline extraction: primitive packets and Math calls, never world objects. */
public final class ExtractPointMath {
    static final String BASE="org/patryk3211/powergrid/electricity/sim/special/";
    static final String PURE="offline/PurePoints";
    record Scalar(String owner,String name,String desc,int index){}
    static void require(boolean value,String text){if(!value)throw new IllegalStateException(text);}
    static MethodNode method(ClassNode node,String name){return node.methods.stream().filter(m->m.name.equals(name)).findFirst().orElseThrow();}
    static AbstractInsnNode next(AbstractInsnNode n){do{n=n.getNext();}while(n!=null&&n.getOpcode()<0);return n;}
    static void load(InsnList code,int index){code.add(new LdcInsnNode(index));code.add(new InsnNode(DALOAD));}
    static final class Model {
        final String kind;final ClassNode source;
        final LinkedHashMap<String,Scalar> fields=new LinkedHashMap<>();
        final LinkedHashMap<String,Integer> voltages=new LinkedHashMap<>(),presence=new LinkedHashMap<>();
        final LinkedHashSet<String> pre=new LinkedHashSet<>(),post=new LinkedHashSet<>();
        final List<Integer> conductances=new ArrayList<>();int size;
        Model(String kind,ClassNode source){
            this.kind=kind;this.source=source;
            for(String name:List.of("startIteration","pnLim"))for(var n:method(source,name).instructions){
                if(n instanceof FieldInsnNode f&&(f.desc.equals("D")||f.desc.equals("I"))){
                    require(f.getOpcode()==GETFIELD||f.getOpcode()==PUTFIELD,"Unexpected scalar field access");
                    fields.computeIfAbsent(f.name,k->new Scalar(f.owner,f.name,f.desc,fields.size()));
                }
            }
            size=fields.size();
            for(String name:kind.equals("bjt")?List.of("collector","node1","node2"):List.of("node1","node2"))voltages.put(name,size++);
            if(kind.equals("pn"))for(String name:List.of("node1","node2"))presence.put(name,size++);
            if(kind.equals("bjt"))for(int i=0;i<5;i++)conductances.add(size++);
            boolean stamped=false;
            for(var n:method(source,"startIteration").instructions){
                if(n instanceof MethodInsnNode m&&(m.name.equals("setConductance")||m.name.equals("updateConductance")))stamped=true;
                if(n instanceof FieldInsnNode f&&f.getOpcode()==PUTFIELD)(stamped?post:pre).add(f.name);
            }
        }
        Map<String,Object> schema(){return Map.of("kind",kind,"class",source.name.replace('/','.'),"size",size,"fields",fields.values(),"voltages",voltages,"presence",presence,"conductances",conductances,"pre",pre,"post",post);}
    }
    static MethodNode extract(Model model,String original,String name,boolean instance){
        MethodNode input=method(model.source,original);
        String desc=instance?"([D"+input.desc.substring(1):input.desc;
        MethodNode result=new MethodNode(ASM9,ACC_PUBLIC|ACC_STATIC,name,desc,null,null);
        input.accept(result);result.localVariables=null;
        result.visibleLocalVariableAnnotations=null;result.invisibleLocalVariableAnnotations=null;
        Set<MethodInsnNode> voltageCalls=Collections.newSetFromMap(new IdentityHashMap<>());
        int stores=0;
        for(var n:result.instructions.toArray()){
            if(n instanceof FrameNode){result.instructions.remove(n);continue;}
            if(n instanceof FieldInsnNode f){
                require(instance,"Static numerical helper reads a field");
                InsnList code=new InsnList();
                if(f.desc.equals("D")||f.desc.equals("I")){
                    Scalar field=model.fields.get(f.name);require(field!=null,"Missing scalar");
                    if(f.getOpcode()==GETFIELD){load(code,field.index());if(f.desc.equals("I"))code.add(new InsnNode(D2I));}
                    else if(f.getOpcode()==PUTFIELD){
                        if(f.desc.equals("I"))code.add(new InsnNode(I2D));
                        code.add(new LdcInsnNode(field.index()));code.add(new InsnNode(DUP_X2));code.add(new InsnNode(POP));code.add(new InsnNode(DASTORE));
                    }else throw new IllegalStateException("Unexpected field opcode");
                }else if(model.voltages.containsKey(f.name)){
                    require(next(n) instanceof MethodInsnNode m&&m.name.equals("getVoltage")&&m.desc.equals("()D"),"Non-voltage use of a terminal");
                    voltageCalls.add((MethodInsnNode)next(n));load(code,model.voltages.get(f.name));
                }else{
                    require(f.name.equals("network")||(model.kind.equals("bjt")&&List.of("collectorBase","collectorEmitter","emitterCollector","collectorEmitterR").contains(f.name)),"Unknown object dependency "+f.name);
                    // The original receiver is now the primitive packet. Child
                    // and network references never enter the numerical method.
                }
                result.instructions.insertBefore(n,code);result.instructions.remove(n);
            }else if(n instanceof MethodInsnNode m){
                if(voltageCalls.contains(m)){result.instructions.remove(n);continue;}
                if(m.owner.equals("java/lang/Math"))continue;
                if(m.name.equals("WrightOmega")||m.name.equals("WrightOmega4")){
                    require(m.getOpcode()==INVOKESTATIC,"Nonstatic omega");m.owner=PURE;m.name=m.name.equals("WrightOmega")?"omega":"omega4";continue;
                }
                if(m.name.equals("pnLim")){
                    m.setOpcode(INVOKESTATIC);m.owner=PURE;m.name=model.kind+"Limit";m.desc="([D"+m.desc.substring(1);m.itf=false;continue;
                }
                if(m.name.equals("potentialDifference")){
                    require(model.kind.equals("pn"),"Unexpected potential difference");m.setOpcode(INVOKESTATIC);m.owner=PURE;m.name="potential";m.desc="([D)D";m.itf=false;continue;
                }
                if(m.name.equals("setConductance")){
                    require(model.kind.equals("bjt")&&m.desc.equals("(D)V")&&stores<5,"Unexpected conductance setter");
                    result.instructions.insertBefore(n,new LdcInsnNode(model.conductances.get(stores++)));
                    m.setOpcode(INVOKESTATIC);m.owner=PURE;m.name="store";m.desc="([DDI)V";m.itf=false;continue;
                }
                if(m.name.equals("updateConductance")){
                    require(model.kind.equals("pn")&&m.desc.equals("(Lorg/patryk3211/powergrid/electricity/sim/AbstractElectricWire;D)V"),"Unexpected network callback");
                    InsnList code=new InsnList();code.add(new InsnNode(POP2));code.add(new InsnNode(POP));code.add(new InsnNode(POP));
                    result.instructions.insertBefore(n,code);result.instructions.remove(n);continue;
                }
                throw new IllegalStateException("Non-numerical call "+m.owner+"."+m.name);
            }
        }
        if(original.equals("startIteration")&&model.kind.equals("bjt"))require(stores==5,"Missing original conductance calls");
        return result;
    }
    static MethodNode store(){
        MethodNode m=new MethodNode(ASM9,ACC_PUBLIC|ACC_STATIC,"store","([DDI)V",null,null);
        m.instructions.add(new VarInsnNode(ALOAD,0));m.instructions.add(new VarInsnNode(ILOAD,3));m.instructions.add(new VarInsnNode(DLOAD,1));m.instructions.add(new InsnNode(DASTORE));m.instructions.add(new InsnNode(RETURN));return m;
    }
    static MethodNode potential(Model pn){
        MethodNode m=new MethodNode(ASM9,ACC_PUBLIC|ACC_STATIC,"potential","([D)D",null,null);
        LabelNode first=new LabelNode(),both=new LabelNode(),onlySecond=new LabelNode();
        m.instructions.add(new VarInsnNode(ALOAD,0));load(m.instructions,pn.presence.get("node1"));m.instructions.add(new InsnNode(DCONST_0));m.instructions.add(new InsnNode(DCMPL));m.instructions.add(new JumpInsnNode(IFNE,first));
        m.instructions.add(new VarInsnNode(ALOAD,0));load(m.instructions,pn.presence.get("node2"));m.instructions.add(new InsnNode(DCONST_0));m.instructions.add(new InsnNode(DCMPL));m.instructions.add(new JumpInsnNode(IFNE,onlySecond));
        m.instructions.add(new InsnNode(DCONST_0));m.instructions.add(new InsnNode(DRETURN));
        m.instructions.add(onlySecond);m.instructions.add(new VarInsnNode(ALOAD,0));load(m.instructions,pn.voltages.get("node2"));m.instructions.add(new InsnNode(DNEG));m.instructions.add(new InsnNode(DRETURN));
        m.instructions.add(first);m.instructions.add(new VarInsnNode(ALOAD,0));load(m.instructions,pn.presence.get("node2"));m.instructions.add(new InsnNode(DCONST_0));m.instructions.add(new InsnNode(DCMPL));m.instructions.add(new JumpInsnNode(IFNE,both));
        m.instructions.add(new VarInsnNode(ALOAD,0));load(m.instructions,pn.voltages.get("node1"));m.instructions.add(new InsnNode(DRETURN));
        m.instructions.add(both);m.instructions.add(new VarInsnNode(ALOAD,0));load(m.instructions,pn.voltages.get("node1"));m.instructions.add(new VarInsnNode(ALOAD,0));load(m.instructions,pn.voltages.get("node2"));m.instructions.add(new InsnNode(DSUB));m.instructions.add(new InsnNode(DRETURN));return m;
    }
    public static void main(String[] args)throws Exception{
        require(args.length==3,"Usage pg.jar classes schema.json");
        Map<String,ClassNode> inputs=new LinkedHashMap<>();
        try(JarFile jar=new JarFile(args[0])){for(String name:List.of("BJTWire","PNJunctionWire")){
            var node=new ClassNode();new ClassReader(jar.getInputStream(jar.getJarEntry(BASE+name+".class"))).accept(node,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);inputs.put(name,node);
        }}
        Model bjt=new Model("bjt",inputs.get("BJTWire")),pn=new Model("pn",inputs.get("PNJunctionWire"));
        var pure=new ClassNode();pure.version=V21;pure.access=ACC_PUBLIC|ACC_FINAL|ACC_SUPER;pure.name=PURE;pure.superName="java/lang/Object";
        for(Model model:List.of(bjt,pn)){
            pure.methods.add(extract(model,"startIteration",model.kind,true));pure.methods.add(extract(model,"pnLim",model.kind+"Limit",true));
        }
        pure.methods.add(extract(pn,"WrightOmega","omega",false));pure.methods.add(extract(pn,"WrightOmega4","omega4",false));
        pure.methods.add(store());pure.methods.add(potential(pn));
        for(MethodNode m:pure.methods)for(var n:m.instructions){
            require(!(n instanceof FieldInsnNode),"Numerical kernel retained field access");
            if(n instanceof MethodInsnNode call)require(call.getOpcode()==INVOKESTATIC&&(call.owner.equals(PURE)||call.owner.equals("java/lang/Math")),"Kernel retained an object/world call");
        }
        ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);pure.accept(writer);byte[] bytes=writer.toByteArray();
        StringWriter errors=new StringWriter();CheckClassAdapter.verify(new ClassReader(bytes),false,new PrintWriter(errors));require(errors.toString().isEmpty(),errors.toString());
        Path output=Path.of(args[1]).toAbsolutePath().resolve(PURE+".class");Files.createDirectories(output.getParent());Files.write(output,bytes,StandardOpenOption.CREATE_NEW);
        Files.writeString(Path.of(args[2]),new GsonBuilder().setPrettyPrinting().create().toJson(Map.of("schema",1,"models",List.of(bjt.schema(),pn.schema()),"primitive_only",true,"original_pg_jar_modified",false)),StandardOpenOption.CREATE_NEW);
        System.out.println("PASS extracted primitive-only PG arithmetic and verified class");
    }
}
