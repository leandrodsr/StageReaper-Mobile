// V6.8 — expõe app/src/main/cpp/MuKvCache.h para o Python (ctypes). g++ -std=c++17 -O2 -shared -fPIC -Iapp/src/main/cpp kvshim.cpp -o libkvshim.so
#include "MuKvCache.h"
using namespace stagereaper::mukv;
extern "C" {
void* kv_alloc(long long b){ return alloc(b); }
void kv_free(void* p){ release((uint8_t*)p); }
void* kv_grow(void* old,long long blocks,long long oc,long long nc,long long keep,long long row){ return grow((const uint8_t*)old,blocks,oc,nc,keep,row); }
int kv_append(void* c,long long cb,void* s,long long sb,long long blocks,long long cap,long long t,long long st,long long row){ return append((uint8_t*)c,cb,(const uint8_t*)s,sb,blocks,cap,t,st,row); }
long long kv_live(){ return liveBytes().load(); }
long long kv_peak(){ return peakBytes().load(); }
}
