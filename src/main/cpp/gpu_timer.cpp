#include <jni.h>
#include <EGL/egl.h>
#include <GLES2/gl2.h>
#include <cstdint>
#include <cstring>

namespace {
constexpr GLenum TIME_ELAPSED=0x88BF, DISJOINT=0x8FBB, AVAILABLE=0x8867, RESULT=0x8866;
using Gen=void (*)(GLsizei,GLuint*);
using Begin=void (*)(GLenum,GLuint);
using End=void (*)(GLenum);
using Get32=void (*)(GLuint,GLenum,GLuint*);
using Get64=void (*)(GLuint,GLenum,uint64_t*);
Gen gen=nullptr;Begin beginQuery=nullptr;End endQuery=nullptr;
Get32 get32=nullptr;Get64 get64=nullptr;
constexpr int STAGES=4,SLOTS=4;
GLuint ids[STAGES][SLOTS]={};
bool pending[STAGES][SLOTS]={};
int cursor[STAGES]={},active=-1,slot=-1;
bool supported=false;
bool extension(const char* list,const char* name){
 if(!list)return false;
 const size_t n=std::strlen(name);
 const char* p=list;
 while((p=std::strstr(p,name))){
  if((p==list||p[-1]==' ')&&(p[n]==' '||p[n]=='\0'))return true;
  p+=n;
 }
 return false;
}
}
extern "C" JNIEXPORT jboolean JNICALL
Java_dev_ascii_engine_GpuTimer_initNative(JNIEnv*,jclass){
 // The previous EGL context may have been destroyed. Its query names are no longer valid.
 supported=false;active=slot=-1;
 std::memset(pending,0,sizeof(pending));std::memset(cursor,0,sizeof(cursor));
 if(!extension(reinterpret_cast<const char*>(glGetString(GL_EXTENSIONS)),"GL_EXT_disjoint_timer_query"))return JNI_FALSE;
 gen=reinterpret_cast<Gen>(eglGetProcAddress("glGenQueriesEXT"));
 beginQuery=reinterpret_cast<Begin>(eglGetProcAddress("glBeginQueryEXT"));
 endQuery=reinterpret_cast<End>(eglGetProcAddress("glEndQueryEXT"));
 get32=reinterpret_cast<Get32>(eglGetProcAddress("glGetQueryObjectuivEXT"));
 get64=reinterpret_cast<Get64>(eglGetProcAddress("glGetQueryObjectui64vEXT"));
 if(!gen||!beginQuery||!endQuery||!get32||!get64)return JNI_FALSE;
 for(int s=0;s<STAGES;s++)gen(SLOTS,ids[s]);
 supported=glGetError()==GL_NO_ERROR;return supported?JNI_TRUE:JNI_FALSE;
}
extern "C" JNIEXPORT void JNICALL
Java_dev_ascii_engine_GpuTimer_beginNative(JNIEnv*,jclass,jint stage){
 if(!supported||active>=0||stage<0||stage>=STAGES)return;
 int i=cursor[stage];if(pending[stage][i])return;
 beginQuery(TIME_ELAPSED,ids[stage][i]);active=stage;slot=i;
}
extern "C" JNIEXPORT void JNICALL
Java_dev_ascii_engine_GpuTimer_endNative(JNIEnv*,jclass){
 if(!supported||active<0)return;
 endQuery(TIME_ELAPSED);pending[active][slot]=true;
 cursor[active]=(slot+1)%SLOTS;active=slot=-1;
}
extern "C" JNIEXPORT void JNICALL
Java_dev_ascii_engine_GpuTimer_pollNative(JNIEnv* env,jclass,jdoubleArray values){
 if(!supported||active>=0)return;
 GLint disjoint=0;glGetIntegerv(DISJOINT,&disjoint);
 jdouble out[STAGES];env->GetDoubleArrayRegion(values,0,STAGES,out);
 for(int s=0;s<STAGES;s++)for(int i=0;i<SLOTS;i++)if(pending[s][i]){
  GLuint ready=0;get32(ids[s][i],AVAILABLE,&ready);
  if(ready){uint64_t ns=0;get64(ids[s][i],RESULT,&ns);pending[s][i]=false;
   if(!disjoint)out[s]=double(ns)*1e-6;
  }
 }
 if(disjoint)for(int s=0;s<STAGES;s++)out[s]=-1;
 env->SetDoubleArrayRegion(values,0,STAGES,out);
}
