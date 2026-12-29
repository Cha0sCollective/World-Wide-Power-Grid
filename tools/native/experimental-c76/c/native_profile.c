#include "solver.h"
#include <windows.h>
uint64_t wwpg_profile_clock(void){LARGE_INTEGER v;QueryPerformanceCounter(&v);return (uint64_t)v.QuadPart;}
uint64_t wwpg_profile_frequency(void){LARGE_INTEGER v;QueryPerformanceFrequency(&v);return (uint64_t)v.QuadPart;}
JNIEXPORT void JNICALL Java_org_cha0scollective_wwpg_benchmark_NativeStages_begin(JNIEnv *env,jclass ignored,jlong pointer){
 solver_t *s=(solver_t*)(uintptr_t)pointer;
 if(!s||s->m_A.m_profile||s->m_profile_in_solve){jclass t=(*env)->FindClass(env,"java/lang/IllegalStateException");if(t)(*env)->ThrowNew(env,t,"Invalid/reentrant native profile begin");return;}
 memset(s->m_profile,0,sizeof(s->m_profile));s->m_profile[0]=WWPG_PROFILE_MAGIC;s->m_profile[1]=wwpg_profile_frequency();s->m_profile[2]=WWPG_STAGE_COUNT;s->m_profile_callback=0;s->m_A.m_profile=s->m_profile;
}
JNIEXPORT jobject JNICALL Java_org_cha0scollective_wwpg_benchmark_NativeStages_finish(JNIEnv *env,jclass ignored,jlong pointer){
 solver_t *s=(solver_t*)(uintptr_t)pointer;
 if(!s||!s->m_A.m_profile||s->m_profile_in_solve||s->m_profile_callback||s->m_profile[0]!=WWPG_PROFILE_MAGIC){jclass t=(*env)->FindClass(env,"java/lang/IllegalStateException");if(t)(*env)->ThrowNew(env,t,"Invalid native profile finish");return NULL;}
 s->m_A.m_profile=NULL;return (*env)->NewDirectByteBuffer(env,s->m_profile,sizeof(s->m_profile));
}
