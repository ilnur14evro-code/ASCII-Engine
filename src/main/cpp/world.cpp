#include <jni.h>
#include <cmath>
#include <cstdint>
#include <algorithm>
#include <array>
namespace {
float mix(float a,float b,float t){return a+(b-a)*t;}
float hash(int x,int z){
 uint32_t v=uint32_t(x)*0x9e3779b9u+uint32_t(z)*0x85ebca6bu;
 v^=v>>16;v*=0x7feb352du;v^=v>>15;v*=0x846ca68bu;
 return float((v^(v>>16))&65535)/32768.f-1;
}
float smooth(float x){return x*x*(3-2*x);}
float noise(float x,float z){
 int i=std::floor(x),j=std::floor(z);
 float u=smooth(x-i),v=smooth(z-j);
 return mix(mix(hash(i,j),hash(i+1,j),u),mix(hash(i,j+1),hash(i+1,j+1),u),v);
}
float height(float x,float z){
 return 5*noise(x/32,z/32)+1.4f*noise(x/12,z/12)+.32f*noise(x/4,z/4);
}
// Match the exact diagonal and vertex heights used by Mesh::tri.
float surface(float x,float z){
 if(!std::isfinite(x)||!std::isfinite(z)||std::abs(x)>8388607.f||std::abs(z)>8388607.f)return 0;
 const float i=std::floor(x),j=std::floor(z);
 const float u=x-i,v=z-j;
 if(u==0 && v==0)return height(i,j);
 const float b=height(i+1,j),c=height(i,j+1);
 if(u+v<=1.f)return (1.f-u-v)*height(i,j)+u*b+v*c;
 return (1.f-v)*b+(1.f-u)*c+(u+v-1.f)*height(i+1,j+1);
}
struct V{float x,y,z,nx,ny,nz,r,g,b;};
struct Mesh{
 V* data;
 int count=0;
 void tri(V a,V b,V c){data[count++]=a;data[count++]=b;data[count++]=c;}
 void canopy(float x,float y,float z,float radius,float h,float tint){
  for(int i=0;i<6;i++){
   float a=i*1.04719755f,b=a+1.04719755f;
   auto point=[&](float t,float r,float dy)->V{
    return {x+r*std::cos(t),y+dy,z+r*std::sin(t),.9f*std::cos(t),.435f,.9f*std::sin(t),.08f,.3f*tint,.19f*tint};
   };
   tri(point(a,radius,0),point((a+b)*.5f,0,h),point(b,radius,0));
  }
 }
};
}
extern "C" JNIEXPORT jfloat JNICALL Java_dev_ascii_engine_Landscape_ground(JNIEnv*,jclass,jfloat x,jfloat z){return surface(x,z);}
extern "C" JNIEXPORT jint JNICALL Java_dev_ascii_engine_Landscape_chunk(JNIEnv* e,jclass,jobject buffer,jint cx,jint cz){
 constexpr int N=16;
 if(!buffer||cx < -524287||cx>524286||cz < -524287||cz>524286)return 0;
 if(e->GetDirectBufferCapacity(buffer)<jlong(sizeof(V)*(N*N*6+4*54)))return 0;
 Mesh m{static_cast<V*>(e->GetDirectBufferAddress(buffer))};
 if(!m.data)return 0;
 V grid[N+1][N+1];
 float heights[N+3][N+3];
 for(int i=-1;i<=N+1;i++)for(int j=-1;j<=N+1;j++)
  heights[i+1][j+1]=height(cx*N+i,cz*N+j);
 for(int i=0;i<=N;i++)for(int j=0;j<=N;j++){
  float x=cx*N+i,z=cz*N+j,h=heights[i+1][j+1];
  float a=heights[i][j+1]-heights[i+2][j+1],b=heights[i+1][j]-heights[i+1][j+2];
  float inv=1/std::sqrt(a*a+b*b+4);
  float t=.8f+.17f*noise(x*.45f,z*.45f);
  grid[i][j]={x,h,z,a*inv,2*inv,b*inv,.28f*t,.47f*t,.32f*t};
 }
 for(int i=0;i<N;i++)for(int j=0;j<N;j++){
  auto a=grid[i][j],b=grid[i+1][j],c=grid[i][j+1],d=grid[i+1][j+1];
  m.tri(a,c,b);m.tri(b,c,d);
 }
 for(int k=0;k<4;k++){
  int u=cx*2+k%2,v=cz*2+k/2;
  float t=hash(u,v);
  if(t<-.25f)continue;
  float x=u*8+4+hash(v+41,u)*2,z=v*8+4+hash(u-83,v)*2;
  float y=surface(x,z)-.35f;
  for(int i=0;i<3;i++)m.canopy(x,y+i*(1+t*.5f),z,1.55f-i*.32f,2.7f+t,.7f+i*.17f);
 }
 return m.count;
}
