// Haafidh-owned transport, not a modification of Tilawa.
const worker = new Worker(new URL('./engine-worker.mjs',import.meta.url),{type:'module'});
const native=window.HaafidhVoice;
const pending=new Map();
let seq=0, take=0, active=false, chain=Promise.resolve(), failed=false;
function fail(error){
  if(failed)return;failed=true;active=false;worker.terminate();
  for(const entry of pending.values()){clearTimeout(entry.timer);entry.reject(error)}
  pending.clear();native.failed(String(error?.message??error));
}
worker.onerror=e=>fail(new Error(e.message||'Worker failed'));
worker.onmessage=({data})=>{
  if(data.event){if(active&&data.take===take)native.event(take,JSON.stringify(data.event));return}
  const entry=pending.get(data.id);if(!entry)return;
  pending.delete(data.id);clearTimeout(entry.timer);
  if(data.error)entry.reject(new Error(data.error));else entry.resolve(data.value);
};
function request(action,args,transfer=[]){
  if(failed)return Promise.reject(new Error('Voice engine closed'));
  const id=++seq;
  return new Promise((resolve,reject)=>{
    const timer=setTimeout(()=>fail(new Error('Voice worker timeout')),action==='load'?90000:30000);
    pending.set(id,{resolve,reject,timer});
    try{worker.postMessage({id,action,args},transfer)}catch(e){fail(e)}
  });
}
function decode(frame){
  const bytes=atob(frame);
  if(bytes.length%2)throw new Error('Invalid PCM');
  const out=new Float32Array(bytes.length/2);
  for(let i=0;i<out.length;i++){
    const s=bytes.charCodeAt(2*i)|(bytes.charCodeAt(2*i+1)<<8);
    out[i]=(s>=32768?s-65536:s)/32768;
  }
  return out;
}
let loaded;
function warmup(){
  loaded??=request('load',[new URL('./tilawa/v2/',location.href).href,'lite']);
  return loaded;
}
window.voiceWarmup=()=>{warmup().catch(fail)};
window.voiceStart=(id,passage)=>{
  chain=chain.then(async()=>{
    await warmup();take=id;active=true;
    await request('start',[id,passage]);native.started(id);
  }).catch(fail);
};
window.voiceFrame=(id,frame,rate)=>{
  chain=chain.then(async()=>{
    if(!active||id!==take)return;
    const samples=decode(frame);
    await request('audio',[id,samples,rate],[samples.buffer]);native.frameDone(id);
  }).catch(fail);
};
window.voiceEnd=id=>{
  chain=chain.then(async()=>{
    if(!active||id!==take)return;
    const mistakes=await request('end',[id]);
    active=false;native.finished(id,JSON.stringify(mistakes));
    await request('cancel',[id]);
  }).catch(fail);
};
native.ready();
