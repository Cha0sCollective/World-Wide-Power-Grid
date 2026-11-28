"""Focused selection/evidence controls. Never starts Gradle or Minecraft."""
import copy
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import test_suites as suites
import suite_evidence as evidence
from graphical_suite import observed, validate_observation


class SelectionChecks(unittest.TestCase):
    def test_every_namespace_is_classified(self):
        self.assertGreaterEqual(suites.audit()['namespaces'],35)

    def test_new_namespace_cannot_silently_disappear(self):
        with tempfile.TemporaryDirectory(dir=suites.ROOT/'build') as d:
            root=Path(d);source=root/'src/main/java/Unknown.java';source.parent.mkdir(parents=True)
            source.write_text('@GameTestHolder("wwpg_new_regression")')
            with self.assertRaisesRegex(ValueError,'Unclassified'):suites.audit(root)

    def test_method_level_namespace_is_audited(self):
        with tempfile.TemporaryDirectory(dir=suites.ROOT/'build') as d:
            root=Path(d);source=root/'src/gameTest/java/Unknown.java';source.parent.mkdir(parents=True)
            source.write_text('@GameTestHolder("wwpg_solver_safety") @GameTest(templateNamespace="wwpg_new_regression")')
            with self.assertRaisesRegex(ValueError,'Unclassified'):suites.audit(root)

    def test_full_headless_has_no_client_launches(self):
        jobs=suites.plan('full-headless')
        self.assertTrue(jobs);self.assertEqual({j['lane'] for j in jobs},{'headless'})
        self.assertEqual(len(jobs),len({j['id'] for j in jobs}))
        self.assertEqual(len([j for j in jobs if j.get('operation')=='prepare']),2)
        self.assertEqual(len([j for j in jobs if j.get('operation')=='reference']),8)
        self.assertEqual(len([j for j in jobs if j.get('operation')=='starter']),4)

    def test_new_regressions_are_selected_on_both_solvers(self):
        for backend in ('NATIVE','JAVA'):
            jobs=suites.plan('full-headless',backends=[backend])
            names={n for job in jobs for n in job.get('namespaces',[])}
            self.assertTrue({'wwpg_contactors','wwpg_api_ownership','wwpg_rhs','wwpg_wire_recovery',
                'wwpg_pause_epoch','wwpg_wire_power','wwpg_display_pulse','wwpg_cee_preparation',
                'wwpg_motor_restoration'}<=names)
            self.assertEqual('wwpg_native_guard' in names,backend=='NATIVE')

    def test_cee_preparation_stays_explicit_and_does_not_expand_release_acceptance(self):
        groups={name for name,cfg in suites.catalog()['groups'].items() if cfg.get('focused_only')}
        self.assertEqual(groups,{'cee-readiness','cee-lifecycle','cee-migration','cee-ownership','cee-adapters','cee-baseline'})
        full=suites.plan('full-headless')
        self.assertFalse(any(job.get('group') in groups for job in full))
        for group in groups:
            jobs=suites.plan('focused',groups=[group],backends=['JAVA'],profiles=['BASE'])
            self.assertEqual(len(jobs),1)
            self.assertEqual(jobs[0]['namespaces'],suites.catalog()['groups'][group]['namespaces'])

    def test_pinout_regressions_do_not_launch_twice(self):
        jobs=suites.plan('full-headless',backends=['NATIVE'],platforms=['windows-latest'])
        self.assertEqual(len([j for j in jobs if j.get('group')=='regression']),4)
        pinout=[j for j in jobs if j.get('group')=='pinout']
        self.assertEqual([j['phase'] for j in pinout],['SETUP','VERIFY','VERIFY','VERIFY'])
        self.assertTrue(all(j['profile']=='ADDONS' and j['namespaces']==['wwpg_pinout'] for j in pinout))
        self.assertTrue(all('wwpg_pinout' not in j['namespaces'] for j in jobs if j.get('group')=='regression'))

    def test_restart_sequences_and_exact_reopens_remain(self):
        jobs=suites.plan('full-headless',backends=['NATIVE'],profiles=['ADDONS'],platforms=['windows-latest'])
        for group in ('yard','workshop','workshop-pinout'):
            source=[j for j in jobs if j.get('group')==group and 'phase' in j]
            self.assertEqual([j['phase'] for j in source],['SETUP','VERIFY','VERIFY','VERIFY'])
            lifecycle=[j for j in jobs if j.get('group') in (group,group+'-extracted')]
            self.assertEqual(len(lifecycle),8)
            self.assertEqual(len({j['world_profile'] for j in lifecycle}),1)
            self.assertEqual(len({j['catalog_group'] for j in lifecycle}),1)
        self.assertEqual([j['phase'] for j in jobs if j.get('group')=='pending'],['SETUP','ARM','VERIFY'])

    def test_fresh_ownership_fixture_does_not_rewire_saved_chunks_on_restart(self):
        jobs=[j for j in suites.plan('full-headless',backends=['JAVA'],profiles=['ADDONS'],platforms=['windows-latest']) if j.get('group')=='api']
        self.assertEqual([j['phase'] for j in jobs],['SETUP','VERIFY','VERIFY','VERIFY'])
        self.assertIn('wwpg_api_ownership',jobs[0]['namespaces'])
        self.assertTrue(all('wwpg_api_ownership' not in j['namespaces'] for j in jobs[1:]))
        self.assertTrue(all({'wwpg_api_restart','wwpg_api_upstream_restart'}<=set(j['namespaces']) for j in jobs))

    def test_no_base_yard_and_no_repeated_reference_per_profile(self):
        jobs=suites.plan('full-headless')
        self.assertTrue(all(j['profile']=='ADDONS' and j['world_profile']=='PINOUT'
                            for j in jobs if j.get('group','').startswith('yard')))
        self.assertTrue(all(j['profile']=='BASE' for j in jobs if j.get('operation')=='reference'))

    def test_current_runtime_gets_complete_world_and_circuit_coverage(self):
        current=suites.catalog()['runtime_loader'];jobs=suites.plan('full-headless')
        self.assertEqual(current,suites.catalog()['loaders'][-1])
        self.assertTrue(all(j['loader']==current for j in jobs if j.get('operation')=='export'))
        circuits=[j for j in jobs if 'circuit' in j or 'circuits' in j]
        self.assertEqual(len(circuits),9*2*2)
        self.assertEqual({j['loader'] for j in circuits},{current})
        names={c for j in circuits for c in j.get('circuits',[j.get('circuit')])}
        self.assertEqual(len(names),12)
        for job in circuits:
            inputs={r:{'path':r+'.jar'} for r in suites.ROLES}
            inputs.update({r:dict(lock,path=r+'.jar') for r,lock in suites.external_mods(suites.catalog()).items()})
            args,directory=suites.command(job,{'version':'TEST_ONLY','artifacts':inputs},Path('scratch'))
            selection=','.join(job['circuits']) if 'circuits' in job else job['circuit']
            self.assertIn('-PtestCircuit='+selection,args)
            self.assertEqual(directory.name,job['group'])

    def test_full_suite_is_recommended_only_and_cannot_expand_to_other_loaders(self):
        jobs=suites.plan('full-headless')
        self.assertEqual(len(jobs),258)
        self.assertEqual({j['loader'] for j in jobs if 'loader' in j},{'21.1.266'})
        for loaders in (['21.1.231'],['21.1.262','21.1.266']):
            with self.assertRaises(ValueError):suites.plan('full-headless',loaders=loaders)
        self.assertEqual(suites.catalog()['recommended_runtime'],dict(neoforge='21.1.266',powergrid='0.6.2',electroenergetics='1.21.1-1.1.4'))

    def test_split_keeps_all_original_namespaces_and_lifecycles_once(self):
        old=suites.read(suites.ROOT/'tools/legacy/test-suites-pre-addons.json')
        old_jobs=suites.plan('full-headless',spec=old)
        new_jobs=suites.plan('full-headless')
        def coverage(job, namespace):
            # World editions are distinct runs. Core and SDK namespaces had
            # performed the same fixtures under both previous worker profiles.
            world = job.get('group','').removesuffix('-extracted') in ('yard','workshop','workshop-pinout')
            return (job['platform'],job['backend'],namespace,job['id'].rsplit('/',1)[-1],
                    suites.world_edition(job) if world else None)
        # Main's legacy contact/transformer cases use these names in full acceptance;
        # this branch owns CEE 132 fixtures under the same names as explicit probes.
        modern_probes={'wwpg_cee_electrocution','wwpg_cee_transformer_reference'}
        required={coverage(j,n) for j in old_jobs for n in j.get('namespaces',[]) if n not in modern_probes}
        self.assertFalse(any(n in modern_probes for j in new_jobs for n in j.get('namespaces',[])))
        observed=[coverage(j,n) for j in new_jobs for n in j.get('namespaces',[])]
        self.assertTrue(required <= set(observed), required-set(observed))
        self.assertEqual(len(observed),len(set(observed)))
        self.assertTrue(all(bool(j['optional_mods'])==(j['profile']=='ADDONS') for j in new_jobs))
        self.assertTrue(all(j['profile']=='ADDONS' for j in new_jobs if j.get('operation')=='starter'))
        batches=[j for j in new_jobs if j.get('circuits')]
        self.assertEqual(len(batches),4)
        self.assertEqual(batches[0]['circuits'],['adder3','oscillator','source-switch','regulator'])
        for case in ('register8','memory-bank','shift4','ram4x4','fused-latch','relay-heater','quiet-heater','source-loss'):
            self.assertEqual(len([j for j in new_jobs if j.get('circuit')==case]),4)
        self.assertEqual(len(old_jobs),342)
        self.assertEqual([j | {'loader': '21.1.266'} for j in suites.plan('graphical',spec=old)],
                         suites.plan('graphical'))
        for name in ('regulator','adder3'):
            job=suites.plan('focused',['circuit-'+name],['JAVA'],['BASE'],platforms=['windows-latest'])[0]
            self.assertEqual(job['circuit'],name)
            self.assertNotIn('circuits',job)

    def test_release_computer_artifact_matches_its_locked_version(self):
        spec = suites.catalog()
        selected = suites.external_mods(spec)['computercraft']
        actual = suites.read(suites.ROOT/'src/gameTest/resources/data/wwpg_tests/runtime-inputs.json')['computercraft']
        self.assertEqual((selected['version'], selected['sha256']), (actual['version'], actual['sha256']))
        old = suites.read(suites.ROOT/'tools/legacy/test-suites-pre-addons.json')
        self.assertNotIn('release_optional_artifacts', old)
        probe = next(item for item in spec['loader_compatibility']['artifacts'] if item['role'] == 'computercraft')
        self.assertEqual(probe['sha256'], actual['legacy']['sha256'])

    def test_batch_cannot_absorb_a_restart_or_addon_only_fixture(self):
        for change in ('phases','addon','circuits'):
            spec=copy.deepcopy(suites.catalog())
            if change=='phases':spec['groups']['circuit-regulator']['phases'].append('VERIFY')
            elif change=='addon':spec['groups']['circuit-regulator']['addon']=True
            else:spec['groups']['circuit-functional']['circuits'].pop()
            with tempfile.TemporaryDirectory(dir=suites.ROOT/'build') as d:
                p=Path(d)/'catalog.json';p.write_text(json.dumps(spec))
                with patch.object(suites,'CATALOG',p),self.assertRaisesRegex(ValueError,'Circuit batch'):
                    suites.catalog()

    def test_batched_templates_contain_the_complete_functional_footprints(self):
        import gzip,struct
        for name in ('adder3','oscillator','source_switch','regulator'):
            raw=gzip.decompress((suites.ROOT/f'src/gameTest/resources/data/wwpg_circuit_{name}/structure/empty.nbt').read_bytes())
            marker=b'\x09\x00\x04size\x03'+struct.pack('>i',3)
            start=raw.index(marker)+len(marker)
            self.assertEqual(struct.unpack('>iii',raw[start:start+12]),(32,8,32))

    def test_focused_requires_scope_and_does_not_expand(self):
        with self.assertRaisesRegex(ValueError,'--group'):suites.plan('focused')
        jobs=suites.plan('focused',['safety'],['JAVA'],['BASE'],platforms=['windows-latest'])
        self.assertEqual(len(jobs),1);self.assertEqual(jobs[0]['group'],'safety')
        with self.assertRaisesRegex(ValueError,'complete catalog'):suites.plan('full-headless',['safety'])
        with self.assertRaisesRegex(ValueError,'local Windows'):suites.plan('graphical',platforms=['ubuntu-24.04'])

    def test_graphics_are_local_explicit_and_have_smoke_coverage(self):
        jobs=suites.plan('graphical')
        self.assertEqual(len(jobs),12)
        self.assertEqual({j['platform'] for j in jobs},{'windows-latest'})
        self.assertTrue(all(j['lane']=='graphical' for j in jobs))
        self.assertFalse(any('representative-visuals' in j['checks'] for j in jobs if j['backend']=='JAVA'))
        self.assertTrue(any(j['scenario']=='base-workshop' for j in jobs))

    def test_manual_workflow_cannot_start_on_push_or_release(self):
        text=(suites.ROOT/'.github/workflows/build.yml').read_text()
        self.assertIn('workflow_dispatch:',text)
        self.assertNotIn('  push:',text);self.assertNotIn('  pull_request:',text)
        self.assertNotIn('  schedule:',text);self.assertNotIn('  release:',text)
        self.assertNotIn('run full-headless',(suites.ROOT/'.github/workflows/packaging-checks.yml').read_text())
        self.assertIn("loader=[spec['runtime_loader']]",text)
        self.assertIn('needs.selection.outputs.matrix',text)
        self.assertNotIn("loader: ['21.1.231'",text)

    def test_workflow_selection_emits_the_eight_recommended_environments(self):
        import subprocess,sys,textwrap
        text=(suites.ROOT/'.github/workflows/build.yml').read_text()
        script=text.split("          python - <<'PY'",1)[1].split('          PY',1)[0]
        with tempfile.TemporaryDirectory(dir=suites.ROOT/'build') as d:
            for development in ('false','true'):
                output=Path(d)/(development+'-matrix.txt')
                subprocess.run([sys.executable,'-c',textwrap.dedent(script)],cwd=suites.ROOT,
                    env=dict(os.environ,GITHUB_OUTPUT=str(output),CEE_DEVELOPMENT=development),check=True)
                matrix=json.loads(output.read_text().removeprefix('matrix='))
                self.assertEqual(matrix['profile'],['BASE','ADDONS'])
                self.assertEqual(matrix['loader'],[suites.catalog()['runtime_loader']])
        self.assertEqual(matrix,dict(os=suites.catalog()['platforms'],backend=['NATIVE','JAVA'],
            profile=['BASE','ADDONS'],loader=['21.1.266']))
        props=dict(line.split('=',1) for line in (suites.ROOT/'gradle.properties').read_text().splitlines() if '=' in line)
        self.assertEqual(props['neo_version'],suites.catalog()['runtime_loader'])
        lock=suites.read(suites.ROOT/'src/gameTest/resources/data/wwpg_tests/runtime-inputs.json')
        for mod in ('powergrid','electroenergetics'):
            self.assertEqual(lock[mod]['version'],suites.catalog()['recommended_runtime'][mod])

    def test_commands_use_frozen_inputs_and_preserve_watchdog(self):
        inputs={'version':'0.2.2-test','artifacts':{r:{'path':'frozen/'+r+'.jar'} for r in suites.ROLES+('reference',)}}
        job=suites.plan('focused',['safety'],['JAVA'],['BASE'],platforms=['windows-latest'])[0]
        args,_=suites.command(job,inputs,Path('scratch'))
        self.assertIn('-PtestArtifact=frozen/runtime.jar',args)
        self.assertEqual(args[args.index('--timeout')+1],'600')
        self.assertIn('-PtestExampleArtifact=frozen/example.jar',args)

    def test_references_prepare_their_loader_before_custom_java_exec(self):
        inputs={'version':'TEST_ONLY','artifacts':{r:{'path':'frozen/'+r+'.jar'} for r in suites.ROLES+('reference',)}}
        jobs=[j for j in suites.plan('full-headless') if j.get('operation')=='reference']
        for job in jobs:
            args,_=suites.command(job,inputs,Path('scratch'))
            task='runUpstreamReferenceServer' if job['reference']=='upstream' else 'runReferenceCompatibilityServer'
            self.assertEqual(args[args.index('createMinecraftArtifacts')+1],task)
            self.assertIn('-Pneo_version='+job['loader'],args)
            self.assertEqual(args[args.index('--timeout')+1],'600')
            self.assertEqual('-PtestRestorationBatch=false' in args,job['reference']=='upstream')


class EvidenceChecks(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory(dir=suites.ROOT/'build');self.addCleanup(self.temp.cleanup)
        self.base=Path(self.temp.name)

    def file(self,name,text):
        path=self.base/name;path.write_text(text,encoding='utf-8');return suites.descriptor(path)

    def test_bound_world_is_resolved_from_its_frozen_manifest_and_cannot_change(self):
        artifacts={r:self.file(r+'.jar','TEST_ONLY '+r) for r in (*suites.ROLES,'gametest')}
        for item in artifacts.values():item['path']=Path(item['path']).name
        world=self.file('world.zip','TEST_ONLY exact world');world['path']='world.zip'
        path=self.base/'bound.json'
        suites.write(path,dict(schema=2,policy='separated-v2',source_sha='a'*40,artifacts=artifacts,worlds={'workshop/BASE':world}))
        self.assertEqual(Path(suites.frozen_inputs(path)['worlds']['workshop/BASE']['path']),self.base/'world.zip')
        (self.base/'world.zip').write_text('changed')
        with self.assertRaisesRegex(ValueError,'Frozen world changed'):suites.frozen_inputs(path)

    def test_actual_reopen_selection_uses_group_with_bound_and_unbound_inputs(self):
        job=next(j for j in suites.plan('full-headless') if j.get('group')=='workshop-extracted')
        self.assertEqual(job['world'],'workshop')
        expected=self.base/f'{job["backend"]}-{job["world_profile"]}-workshop.zip'
        self.assertEqual(suites.archive_for_reopen(job,{},self.base),expected)
        item=self.file('fixed-world.zip','TEST_ONLY fixed metadata')
        inputs={'worlds':{'workshop/'+job['world_profile']:item}}
        self.assertEqual(suites.archive_for_reopen(job,inputs,self.base),Path(item['path']))
        Path(item['path']).write_text('changed')
        with self.assertRaisesRegex(ValueError,'Changed bound'):suites.archive_for_reopen(job,inputs,self.base)

    def test_missing_or_failed_headless_reports_do_not_pass(self):
        with self.assertRaisesRegex(ValueError,'Missing'):evidence.validate_reports([], 'full-headless','a'*40,{})
        report=dict(schema=2,policy='separated-v2',suite='full-headless',status='failed')
        path=self.base/'failed.json';suites.write(path,report)
        with self.assertRaisesRegex(ValueError,'Incomplete'):evidence.validate_reports([path],'full-headless','a'*40,{})

    def test_process_exit_zero_without_completion_is_rejected(self):
        expected=suites.plan('focused',['safety'],['JAVA'],['BASE'],platforms=['windows-latest'])[0]
        proof=dict(completed=False,required_tests_passed=0)
        actual=dict(expected,status='passed',exit_code=0,log=self.file('log','exit zero'),proof=self.file('proof.json',json.dumps(proof)))
        with self.assertRaisesRegex(ValueError,'complete'):evidence.validate_job(actual,expected,{},self.base)

    def passing_headless_fragment(self):
        job=suites.plan('focused',['safety'],['JAVA'],['BASE'],[suites.catalog()['runtime_loader']],['windows-latest'])[0]
        artifacts={role:self.file(role+'.jar','TEST_ONLY '+role) for role in suites.ROLES}
        from zipfile import ZipFile
        runtime=self.base/'runtime.jar'
        with ZipFile(runtime,'w') as jar:
            jar.writestr('org/cha0scollective/wwpg/gametest/WiringGameTests.class',b'TEST_ONLY legacy fixture')
        artifacts['runtime']=suites.descriptor(runtime)
        hashes={role:item['sha256'] for role,item in artifacts.items()}
        proof=dict(completed='actual completion',required_tests_passed=50,profile='BASE',backend='JAVA',
            sha256=hashes['runtime'],phase='SETUP',neoforge=job['loader'],namespaces=','.join(job['namespaces']),
            addon_artifacts={r:{'sha256':hashes[r]} for r in ('example','upstream_example')})
        log='GAME TESTS COMPLETE\nAll 50 required tests passed\nAll dimensions are saved\nWWPG_TEST_BACKEND_CONFIG: requested=JAVA, configured=JAVA\n'
        log+=self.loaded_inventory(job)
        actual=dict(job,status='passed',exit_code=0,log=self.file('log',log),proof=self.file('proof.json',json.dumps(proof)))
        inputs=dict(schema=2,policy='separated-v2',source_sha='a'*40,artifacts=artifacts,
                    catalog_sha256=suites.sha(suites.CATALOG))
        report=dict(schema=2,policy='separated-v2',source_sha='a'*40,suite='full-headless',status='passed',not_run=[],
            planning_revision=suites.catalog()['planning_revision'],
            artifact_hashes=hashes,catalog=suites.descriptor(suites.CATALOG),inputs=self.file('inputs.json',json.dumps(inputs)),jobs=[actual])
        path=self.base/'result.json';suites.write(path,report)
        return path,report,proof

    def loaded_inventory(self, job, extra=None):
        loaded=dict(neoforge={'version':job['loader']},powergrid={},electroenergetics={},wwpg={})
        return 'WWPG_RUNTIME_INPUTS_VERIFIED: '+json.dumps(loaded | (extra or {}))+'\n'

    def test_base_rejects_optional_jars_and_addons_require_pinned_loaded_hashes(self):
        spec=suites.catalog(); loader=spec['runtime_loader']
        external=suites.external_mods(spec)['gauged']
        role='gauged'; mod=external['mod_id']; sha=external['sha256']
        base=dict(loader=loader,optional_mods=[])
        addons=dict(loader=loader,optional_mods=[role])
        inputs={'artifact_hashes':{role:sha}}
        log=self.loaded_inventory(base)
        with_jar=self.loaded_inventory(base,{mod:{'sha256':sha}})
        evidence.validate_optional_installation(log,base,inputs,spec)
        evidence.validate_optional_installation(with_jar,addons,inputs,spec)
        for wrong,expected in ((with_jar,base),(log,addons),
                               (self.loaded_inventory(base,{mod:{'sha256':'bad'}}),addons)):
            with self.subTest(log=wrong),self.assertRaises(ValueError):
                evidence.validate_optional_installation(wrong,expected,inputs,spec)

    def test_passing_fragment_cannot_claim_complete_suite(self):
        path,report,_=self.passing_headless_fragment()
        self.assertEqual(evidence.validate_reports([path],'full-headless','a'*40,report['artifact_hashes'],complete=False),{report['jobs'][0]['id']})
        with self.assertRaisesRegex(ValueError,'Missing full-headless'):evidence.validate_reports([path],'full-headless','a'*40,report['artifact_hashes'])

    def test_separated_process_proof_must_match_the_companion(self):
        _,report,proof=self.passing_headless_fragment()
        expected=suites.plan('focused',['safety'],['JAVA'],['BASE'],[suites.catalog()['runtime_loader']],['windows-latest'])[0]
        report['artifact_hashes']['gametest']='b'*64
        actual=report['jobs'][0]
        with self.assertRaisesRegex(ValueError,'companion differs'):
            evidence.validate_job(actual,expected,report,self.base)
        proof['test_fixture_artifact']={'sha256':'b'*64}
        actual['proof']=self.file('paired-proof.json',json.dumps(proof))
        evidence.validate_job(actual,expected,report,self.base)
        proof['test_fixture_artifact']['sha256']='c'*64
        actual['proof']=self.file('wrong-companion.json',json.dumps(proof))
        with self.assertRaisesRegex(ValueError,'companion differs'):
            evidence.validate_job(actual,expected,report,self.base)

    def test_continuation_retains_passing_group_without_relabelling_failed_attempt(self):
        path,report,_=self.passing_headless_fragment()
        report.update(status='failed',failure='TEST_ONLY later lifecycle failure')
        path.write_text(json.dumps(report))
        first=report['jobs'][0]
        api0={k:v for k,v in first.items() if k not in ('status','exit_code','proof','log')}
        api0.update(id='TEST_ONLY/api/0-SETUP',group='api',catalog_group='api',phase='SETUP')
        api1=dict(api0,id='TEST_ONLY/api/1-VERIFY',phase='VERIFY')
        safety={k:v for k,v in first.items() if k not in ('status','exit_code','proof','log')}
        output=self.base/'continued'
        with patch.object(evidence,'plan',return_value=[safety,api0,api1]),patch.object(suites,'execute') as execute,patch('subprocess.check_output',return_value=''):
            planned=evidence.continue_headless(path,self.base/'inputs.json',output,'TEST_ONLY plan',None,plan_only=True)
            execute.assert_not_called();self.assertFalse(output.exists())
            self.assertEqual(planned['retained_jobs'],[first['id']])
            evidence.continue_headless(path,self.base/'inputs.json',output,'TEST_ONLY investigated fixture repair',None)
            self.assertEqual([j['id'] for j in execute.call_args.args[0]],[api0['id'],api1['id']])
            self.assertEqual(suites.read(path)['status'],'failed')
            view=suites.read(output/'retained.json')
            self.assertEqual(view['status'],'reused');self.assertEqual(view['original_status'],'failed')
            self.assertEqual(evidence.validate_reports([output/'retained.json'],'full-headless','a'*40,report['artifact_hashes'],complete=False),{first['id']})
            view['jobs'][0]['exit_code']=1
            (output/'retained.json').write_text(json.dumps(view))
            with self.assertRaisesRegex(ValueError,'did not actually pass'):
                evidence.validate_reports([output/'retained.json'],'full-headless','a'*40,report['artifact_hashes'],complete=False)

    def test_continuation_keeps_starter_on_its_distinct_catalog_loader(self):
        path,report,_=self.passing_headless_fragment()
        first=report['jobs'][0]
        safety={k:v for k,v in first.items() if k not in ('status','exit_code','proof','log')}
        starter=dict(id='windows-latest/JAVA/starter',lane='headless',operation='starter',
            platform='windows-latest',loader='21.1.248',backend='JAVA',profile='BASE')
        report['jobs'].append(dict(starter,status='failed',exit_code=1))
        report['status']='failed';path.write_text(json.dumps(report))
        with patch.object(evidence,'plan',return_value=[safety,starter]),patch('subprocess.check_output',return_value=''):
            result=evidence.continue_headless(path,self.base/'inputs.json',self.base/'planned',
                'TEST_ONLY starter failure',None,'windows-latest/'+suites.catalog()['runtime_loader']+'/JAVA/BASE',plan_only=True)
        self.assertEqual(result['retained_jobs'],[first['id']])
        self.assertEqual(result['jobs'],[starter])
        self.assertEqual(result['jobs'][0]['loader'],'21.1.248')

    def test_continuation_rebuilds_an_incomplete_world_without_repeating_the_other_edition(self):
        path,report,_=self.passing_headless_fragment()
        jobs=[j for j in suites.plan('full-headless',backends=['JAVA'],profiles=['ADDONS'],platforms=['windows-latest'])
              if j.get('catalog_group')=='workshop']
        report.update(status='failed',jobs=[dict(j,status='passed') for j in jobs[:-1]])
        path.write_text(json.dumps(report))
        with patch.object(evidence,'plan',return_value=jobs),patch.object(evidence,'validate_job'),patch('subprocess.check_output',return_value=''):
            result=evidence.continue_headless(path,self.base/'inputs.json',self.base/'planned',
                'TEST_ONLY lost PINOUT reopen',None,plan_only=True)
        self.assertEqual(result['retained_jobs'],[j['id'] for j in jobs if j['world_profile']=='BASE'])
        self.assertEqual(result['jobs'],[j for j in jobs if j['world_profile']=='PINOUT'])

    def test_auxiliary_starter_cannot_smuggle_another_worker_into_continuation(self):
        path,report,_=self.passing_headless_fragment()
        first=report['jobs'][0]
        safety={k:v for k,v in first.items() if k not in ('status','exit_code','proof','log')}
        starter=dict(id='windows-latest/JAVA/starter',lane='headless',operation='starter',
            platform='windows-latest',loader='21.1.248',backend='JAVA',profile='BASE')
        report['jobs'].append(dict(starter,id='windows-latest/NATIVE/starter',backend='NATIVE',status='failed'))
        path.write_text(json.dumps(report))
        with patch.object(evidence,'plan',return_value=[safety,starter]),patch('subprocess.check_output',return_value=''):
            with self.assertRaisesRegex(ValueError,'outside the selected environment'):
                evidence.continue_headless(path,self.base/'inputs.json',self.base/'blocked',
                    'TEST_ONLY mixed worker',None,plan_only=True)

    def test_missing_execution_report_requires_explicit_selected_environment_rerun(self):
        _,report,_=self.passing_headless_fragment()
        missing=self.base/'unavailable.json'
        with self.assertRaisesRegex(ValueError,'explicit selected-environment'):
            evidence.continue_headless(missing,self.base/'inputs.json',self.base/'blocked','TEST_ONLY',None)
        job={k:v for k,v in report['jobs'][0].items() if k not in ('status','exit_code','proof','log')}
        with patch.object(evidence,'plan',return_value=[job]),patch.object(suites,'execute') as execute,patch('subprocess.check_output',return_value=''):
            output=self.base/'fresh'
            evidence.continue_headless(missing,self.base/'inputs.json',output,'TEST_ONLY missing evidence',None,
                'windows-latest/'+suites.catalog()['runtime_loader']+'/JAVA/BASE',True)
            self.assertEqual(execute.call_args.args[0],[job])
            self.assertFalse((output/'retained.json').exists())
            self.assertFalse(suites.read(output/'index.json')['original_report_available'])

    def test_batch_cannot_pass_with_missing_case_trace_or_changed_selection(self):
        _,report,proof=self.passing_headless_fragment()
        job=suites.plan('focused',['circuit-functional'],['JAVA'],['BASE'],platforms=['windows-latest'])[0]
        proof.update(namespaces=','.join(job['namespaces']),circuit=','.join(job['circuits']),required_tests_passed=4)
        log='GAME TESTS COMPLETE\nAll 4 required tests passed\nAll dimensions are saved\nWWPG_TEST_BACKEND_CONFIG: requested=JAVA, configured=JAVA\n'
        log+=self.loaded_inventory(job)
        log+=''.join('WWPG_CIRCUIT_BEGIN case='+c+' substeps=16\n' for c in job['circuits'])
        actual=dict(job,status='passed',exit_code=0,proof=self.file('batch.json',json.dumps(proof)),log=self.file('batch.log',log),
            circuit_traces={c:self.file(c+'.csv','TEST_ONLY electrical trace') for c in job['circuits']})
        evidence.validate_job(actual,job,report,self.base)
        for failure in ('trace','case','count','selection','empty','log-count'):
            broken=copy.deepcopy(actual);p=copy.deepcopy(proof)
            if failure=='trace':broken['circuit_traces'].pop('oscillator')
            elif failure=='case':broken['log']=self.file('missing-case.log',log.replace('WWPG_CIRCUIT_BEGIN case=oscillator substeps=16',''))
            elif failure=='empty':broken['circuit_traces']['oscillator']=self.file('empty.csv','')
            elif failure=='log-count':broken['log']=self.file('count-mismatch.log',log.replace('All 4 required','All 3 required'))
            else:
                if failure=='count':p['required_tests_passed']=3
                else:p['circuit']='adder3'
                broken['proof']=self.file(failure+'.json',json.dumps(p))
            with self.subTest(failure=failure),self.assertRaises(ValueError):evidence.validate_job(broken,job,report,self.base)

    def test_actual_restart_phase_and_artifacts_are_checked(self):
        path,report,proof=self.passing_headless_fragment();proof['phase']='VERIFY'
        report['jobs'][0]['proof']=self.file('wrong-phase.json',json.dumps(proof));path.write_text(json.dumps(report))
        with self.assertRaisesRegex(ValueError,'Lifecycle'):evidence.validate_reports([path],'full-headless','a'*40,report['artifact_hashes'],complete=False)

    def test_loaded_artifact_mismatch_cannot_pass(self):
        path,report,proof=self.passing_headless_fragment();proof['sha256']='0'*64
        report['jobs'][0]['proof']=self.file('wrong-runtime.json',json.dumps(proof));path.write_text(json.dumps(report))
        with self.assertRaisesRegex(ValueError,'loaded artifact'):evidence.validate_reports([path],'full-headless','a'*40,report['artifact_hashes'],complete=False)

    def test_portable_fragment_can_be_validated_without_original_paths(self):
        from bundle_suite_evidence import bundle
        path,report,_=self.passing_headless_fragment();portable=bundle(path,self.base/'portable')
        # Portable descriptors use workspace-relative object paths even when
        # their containing JSON lives deeper in the object directory.
        self.assertTrue(evidence.validate_reports([portable],'full-headless','a'*40,report['artifact_hashes'],complete=False))

    @unittest.skipUnless(os.name=='nt','Windows extended paths')
    def test_long_retained_helper_path_is_verified_and_portable_without_relaunch(self):
        from bundle_suite_evidence import bundle
        from graphical_suite import verify_file
        path=self.base/('a'*90)/('b'*90)/('c'*40+'.java')
        extended=Path('\\\\?\\'+str(path));extended.parent.mkdir(parents=True)
        extended.write_bytes(b'TEST_ONLY retained helper source')
        self.addCleanup(extended.unlink)
        item=suites.descriptor(extended);item['path']=str(path)
        self.assertEqual(verify_file(item,self.base).read_bytes(),extended.read_bytes())
        source=self.base/'long.json';source.write_text(json.dumps(dict(helper=item)))
        portable=bundle(source,self.base/'short-portable')
        copied=suites.read(portable)['helper']
        self.assertEqual(evidence.locked(copied,self.base).read_bytes(),extended.read_bytes())

    def test_historical_review_is_not_current_release_evidence(self):
        cohort=self.file('historical.json',json.dumps(dict(historical_review_only=True)))
        manifest=dict(acceptance_policy='separated-v2',source_sha='a'*40,
            artifacts={r:{'sha256':'a'*64} for r in suites.ROLES},
            headless_acceptance=cohort,graphical_acceptance=cohort)
        gate=type('Gate',(),{'locked_file':staticmethod(lambda item,base:Path(item['path']))})()
        with self.assertRaisesRegex(ValueError,'Historical review'):
            evidence.validate_release(manifest,self.base,gate)

    def test_release_cannot_substitute_headless_for_graphical(self):
        manifest=dict(acceptance_policy='separated-v2',artifacts={r:{'sha256':'a'*64} for r in suites.ROLES},headless_acceptance={})
        with self.assertRaisesRegex(ValueError,'Independent headless and graphical'):evidence.validate_release(manifest,self.base,None)

    def test_forged_client_pass_flags_are_not_coverage(self):
        job=suites.plan('graphical',backends=['JAVA'],profiles=['BASE'])[0]
        self.assertEqual(observed(job,{'client':'passed=true\nCI_SMOKE_CLIENT_COMPLETE'}),set())

    def test_workshop_visuals_require_panel_front_and_board_top_observations(self):
        job=next(j for j in suites.plan('graphical') if j['id']=='workshop-integrated/NATIVE/PINOUT')
        text='CI_SMOKE_SERVER_COMPLETE\nCI_SMOKE_CLIENT_COMPLETE\nCI_ADDON_VISUALS_PASSED\n'
        self.assertNotIn('addon-visuals',observed(job,{'client':text}))
        text+='CI_ADDON_PANEL_FRONT_PASSED\nCI_ADDON_BOARD_TOP_PASSED\n'
        self.assertIn('addon-visuals',observed(job,{'client':text}))

    def test_shutdown_requires_click_title_and_saved_server(self):
        job=suites.plan('graphical',backends=['JAVA'],profiles=['BASE'])[0]
        hashes={r:r for r in suites.ROLES}
        helper=self.file('helper.jar','binary')
        launch=self.file('launch.json',json.dumps(dict(helper=helper,helper_sources=[self.file('source.java','source')])))
        logs={'client':self.file('client.log','CI_SMOKE_CLIENT_COMPLETE')}
        proof=dict(schema=2,scenario_id=job['id'],backend=job['backend'],profile=job['profile'],loader=job['loader'],
            source_sha='a'*40,artifact_hashes=hashes,passed=True,world=self.file('world.zip','world'),launch=launch,
            processes={'client':{'exit_code':0}},logs=logs,screenshots=[])
        with self.assertRaisesRegex(ValueError,'Save and Quit'):validate_observation(proof,job,dict(source_sha='a'*40,artifact_hashes=hashes),self.base)
        wrong=copy.deepcopy(proof);wrong['backend']='NATIVE'
        with self.assertRaisesRegex(ValueError,'environment'):validate_observation(wrong,job,dict(source_sha='a'*40,artifact_hashes=hashes),self.base)

        # A normal shutdown does not turn a failed highlight probe into a pass.
        text='CI_SAVE_QUIT_CLICK: Save and Quit\nCI_SAVE_QUIT_TITLE_PASSED\nAll dimensions are saved\n'
        text+='NeoForge mod loading, version '+job['loader']+'\n'
        for role in ('runtime','example','upstream_example'):text+='CI_LOADED_ARTIFACT: '+role+' '+hashes[role]+'\n'
        text+=f'WWPG_TEST_BACKEND_CONFIG: requested={job["backend"]}, configured={job["backend"]}\nCEE_TERMINAL_HIGHLIGHT_CLIENT_FAILED\n'
        proof['logs']['client']=self.file('failed-highlight.log',text)
        with self.assertRaisesRegex(ValueError,'platform spawn'):
            validate_observation(proof,job,dict(source_sha='a'*40,artifact_hashes=hashes),self.base)
        text+='CI_WORKSHOP_INITIAL_SPAWN_PASSED\n'
        proof['logs']['client']=self.file('observed-spawn-failed-highlight.log',text)
        with self.assertRaisesRegex(ValueError,'Client failure remains'):
            validate_observation(proof,job,dict(source_sha='a'*40,artifact_hashes=hashes),self.base)

    def test_starter_requires_observed_integrated_mode_even_after_clean_shutdown(self):
        job=next(j for j in suites.plan('graphical') if j['id']=='starter/JAVA/BASE')
        hashes={r:r for r in suites.ROLES}
        launch=self.file('sdk-launch.json',json.dumps(dict(helper=self.file('sdk-helper.jar','binary'),helper_sources=[self.file('sdk-source.java','source')])))
        text='CI_SAVE_QUIT_CLICK: Save and Quit\nCI_SAVE_QUIT_TITLE_PASSED\nAll dimensions are saved\nCI_WORKSHOP_INITIAL_SPAWN_PASSED\n'
        proof=dict(schema=2,scenario_id=job['id'],backend=job['backend'],profile=job['profile'],loader=job['loader'],
            source_sha='a'*40,artifact_hashes=hashes,passed=True,world=self.file('sdk-world.zip','world'),launch=launch,
            processes={'client':{'exit_code':0}},logs={'client':self.file('sdk-mode-missing.log',text)},screenshots=[])
        with self.assertRaisesRegex(ValueError,'execution mode'):
            validate_observation(proof,job,dict(source_sha='a'*40,artifact_hashes=hashes),self.base)

    def test_portable_copy_retains_original_json_and_hashes(self):
        from bundle_suite_evidence import bundle
        raw=self.base/'nested.json';raw.write_text(json.dumps({'source_sha':'a'*40,'log':self.file('raw.log','actual log')}))
        report=self.base/'report.json';report.write_text(json.dumps({'proof':suites.descriptor(raw)}));before=raw.read_bytes()
        result=bundle(report,self.base/'portable');copied=suites.read(result)
        view=suites.read(suites.ROOT/copied['proof']['path'])
        original=suites.ROOT/view['_original_record']['path']
        self.assertEqual(original.read_bytes(),before);self.assertEqual(raw.read_bytes(),before)
        self.assertEqual(view['source_sha'],'a'*40)

    def test_portable_evidence_can_be_bundled_again_with_opaque_original_records(self):
        from bundle_suite_evidence import bundle
        directory=self.base/'raw';directory.mkdir()
        artifact=directory/'candidate.jar';artifact.write_bytes(b'TEST_ONLY')
        item=suites.descriptor(artifact);item['path']=artifact.name
        source=directory/'inputs.json';source.write_text(json.dumps({'artifact':item}))
        report=self.base/'report.json';report.write_text(json.dumps({'inputs':suites.descriptor(source)}))
        first=bundle(report,self.base/'portable-1')
        artifact.unlink();source.unlink()
        second=bundle(first,self.base/'portable-2')
        view=suites.read(evidence.locked(suites.read(second)['inputs'],second.parent))
        self.assertEqual(evidence.locked(view['artifact'],second.parent).read_bytes(),b'TEST_ONLY')

    def test_preparation_snapshots_external_junit_before_worker_download(self):
        from ci_prepare import retain_preparation
        original = self.file('outside-campaign.xml','<testsuite tests="1" failures="0" errors="0"/>')
        output=self.base/'campaign';output.mkdir()
        path=retain_preparation(output,dict(junit=[original],platform='windows-latest'))
        Path(original['path']).unlink()
        proof=suites.read(path)
        self.assertTrue(evidence.locked(proof['junit'][0],output).is_file())
        self.assertTrue((output/'preparation-original.json').is_file())

    def test_catalog_is_retained_independently_of_later_edits(self):
        source=self.base/'mutable-catalog.json';source.write_text('{"original":true}')
        output=self.base/'attempt';output.mkdir()
        with patch.object(suites,'CATALOG',source):record=suites.snapshot_catalog(output)
        source.write_text('{"changed":true}')
        self.assertEqual(suites.read(evidence.locked(record,output)),{'original':True})


if __name__=='__main__':unittest.main()
