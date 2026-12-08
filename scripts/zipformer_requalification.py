#!/usr/bin/env python3
"""Requalify the unmodified official Zipformer batch engine. Public Hussary audio only.
Compare the historical restricted host adapter with the complete official asset set.
Never interpret a successful process exit as product/acoustic qualification."""
import hashlib, json, os, pathlib, subprocess, wave, sys
from functools import lru_cache
P=pathlib.Path
# Do not let the corrective acoustic experiment modify the validated live path.
BASELINE="57cc9df5ae87234316d420abfeb0b1bbf642ed0f"
subprocess.run(["git","fetch","--depth=1","origin",BASELINE],check=True)
subprocess.run(["git","diff","--exit-code",BASELINE,"HEAD","--","hifz-app","hifz-core","voice-runtime"],check=True)
print("PASS: live reveal, Hifz and existing Android integration unchanged")
ROOT=P(sys.argv[1]).resolve()
ROOT.mkdir(parents=True, exist_ok=True)
os.chdir(ROOT)
def run(*args, **kw): return subprocess.run(args,check=True,**kw)
def sha(p): return hashlib.sha256(P(p).read_bytes()).hexdigest()
def fetch(url,p):
    p=P(p); p.parent.mkdir(parents=True,exist_ok=True)
    run("curl","-fL","--retry","3","--connect-timeout","30","-o",str(p),url)
    return p
UPSTREAM="c9297f4b8d85ef9bcf7fdf45101d4fc460505cee"
packages={"sherpa_onnx":"1.13.8","sherpa_onnx_linux":"1.13.8",
          "archive":"4.3.0","posix":"6.0.2","ffi":"2.2.0","path":"1.9.1"}
paths={}
for name,version in packages.items():
    dst=ROOT/"packages"/name; dst.mkdir(parents=True,exist_ok=True)
    archive=fetch(f"https://pub.dev/api/archives/{name}-{version}.tar.gz",ROOT/f"{name}.tar.gz")
    run("tar","-xzf",str(archive),"-C",str(dst))
    paths[name]=dst
# 5.1.0 is the upstream source version, not a published pub.dev archive.
# Fetch the exact official commit; no modifications to engine source or assets.
upstream=ROOT/"packages/quran_library"
upstream.mkdir(parents=True,exist_ok=True)
run("git","-C",str(upstream),"init","-q")
run("git","-C",str(upstream),"remote","add","origin","https://github.com/alheekmahlib/quran_library.git")
run("git","-C",str(upstream),"fetch","--depth=1","--filter=blob:none","origin",UPSTREAM)
run("git","-C",str(upstream),"sparse-checkout","init","--cone")
run("git","-C",str(upstream),"sparse-checkout","set","lib","assets/quran_lab")
run("git","-C",str(upstream),"checkout","--detach",UPSTREAM)
assert subprocess.check_output(["git","-C",str(upstream),"rev-parse","HEAD"],text=True).strip()==UPSTREAM
paths["quran_library"]=upstream
model=fetch("https://github.com/alheekmahlib/quran_audio/releases/download/zipformer-model-v1/zipformer_p_arabic_v3.1.int8.onnx",ROOT/"model.onnx")
assert sha(model)=="31755836528da336a6192121cd7bc82cb41752dddb65566fd000b89c8686da6b"
wordmap=paths["quran_library"]/"assets/quran_lab/unit_word_map.json.gz"
assert wordmap.is_file() and wordmap.stat().st_size>0,"Pinned upstream commit lacks official word map"
data=wordmap.read_bytes()
assert hashlib.sha1(("blob "+str(len(data))+"\0").encode()+data).hexdigest()=="ca1e474804f72e6aded32bd4b21b4cd3f31fa799"

audiohash={"26":"83353ee81e46bde64a63ec306043b1eb2cfc99c3a38f7fe504ebd538f4249ffe","27":"94cf1ddff18a0e675ce573ae2dab25ad867798877b8225fd92c977b9d640dc1a","30":"9597a5ab72e10476635fa9b86a74d5e8ae2ce1ea3ac1040f81bd641932cb93fc","31":"c7731fb854a3bb7240b442bca6c93cf2a853e84974ab9ff229b64d6a54c7a8ec","37":"9416d3ba73478afc41c4c2c19b89ea0fadc795ee8511e25f69947b5033f4b3d1","42":"557f5c1a7f9fcc15c207dde064a6ea581f70df7da0de6459b9f931ffd5b49f7f","68":"bbad840a9f58358df77589b76ac258a1b2a3c9b106098fed9cf746ad6d948c4f","74":"24c00654c1b4dabc1e736d979efc77e7c4a591fb725cabac6c6c9ce6d0f940ce","76":"1aec4c2bbfad1143eb77c657e1d8d917765a85eb01df653201e2b8df5f34f722","91":"727ec7832fef9fafeeac795f78379bf6cd2d5536daab3e270b6194194f507708","110":"f536cb2b9757ae233681486688a2eb35eb39f6678e487766462e2e1fd0780aeb","120":"e4de7017c659c4ab0889b113659fb0410862d04cdbabc103f2483430c4a7a395","134":"53f00dfd471aacf587d0f3e40fb0303308f3ddaddbac44f77c82396581581289","140":"aad3ec69870786839f4be61f48feefb0b66da0e3958c107af2ec163c782db985","141":"344b0e4ecc1c6f2506220156f26818b0c276cc41638c06f3fdad3e8b20a39a1a"}
pairs=[("voyelle",27,6,120,19,7470,8420,34160,34900),("voyelle",42,3,26,17,2060,3180,26490,27560),("voyelle",31,2,37,2,1750,2830,3090,4240),("voyelle",30,3,68,4,1910,3090,2530,3700),("voyelle",91,4,76,4,2980,4350,2830,4110),("voyelle",37,2,31,2,3090,4240,1750,2830),("lettre",110,16,134,15,28980,30650,25520,27530),("lettre",134,15,110,16,25520,27530,28980,30650),("lettre",140,30,141,15,53300,55330,23670,25600),("lettre",141,15,140,30,23670,25600,53300,55330),("lettre",74,37,141,15,69970,71870,23670,25600)]
@lru_cache(None)
def pcm(ayah):
    name=f"002{ayah:03d}.mp3"
    path=fetch("https://everyayah.com/data/Husary_Muallim_128kbps/"+name,ROOT/"audio"/name)
    assert sha(path)==audiohash[str(ayah)],name
    return subprocess.check_output(["ffmpeg","-v","error","-i",str(path),"-ar","16000","-ac","1","-f","s16le","-"])
corpus=ROOT/"corpus";corpus.mkdir(exist_ok=True)
rows=[]
for i,(kind,a,w,da,dw,start,end,ds,de) in enumerate(pairs,1):
    raw=pcm(a);donor=pcm(da)
    assert 0<=start<end<=len(raw)/32 and 0<=ds<de<=len(donor)/32
    for edit,data in [(False,raw),(True,raw[:start*32]+donor[ds*32:de*32]+raw[end*32:])]:
        ident=f"{i:02d}-{kind}-{'modifie' if edit else 'temoin'}"; f=corpus/(ident+".wav")
        with wave.open(str(f),"wb") as out: out.setparams((1,2,16000,0,"NONE","not compressed"));out.writeframes(data)
        rows.append(dict(id=ident,kind=kind,ayah=a,word=w,edited=edit,sha256=sha(f)))
(ROOT/"manifest.json").write_text(json.dumps(rows,indent=2))
def write(path,s): p=ROOT/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(s)
write("host/flutter/lib/services.dart", """import 'dart:io';
import 'dart:typed_data';
class HostAssetBundle {
  Directory? library;
  int mapReads=0;
  File resolve(String key) {
    final path=key.replaceFirst('packages/quran_library/','');
    final allow=<String>['assets/quran_lab/tokens.txt','assets/quran_lab/ordered_quran_phonemes.json.gz'];
    if(Platform.environment['HAAFIDH_WORD_MAP']=='1') allow.add('assets/quran_lab/unit_word_map.json.gz');
    if(!allow.contains(path)) throw StateError('Asset outside qualification: '+key);
    return File(library!.path+'/'+path);
  }
  Future<String> loadString(String key)=>resolve(key).readAsString();
  Future<ByteData> load(String key) async {
    final bytes=await resolve(key).readAsBytes();
    if(key.endsWith('unit_word_map.json.gz')) mapReads++;
    return ByteData.sublistView(bytes);
  }
}
final rootBundle=HostAssetBundle();
""")
write("host/path_provider/lib/path_provider.dart","""import 'dart:io';
Directory? supportDirectory;
Future<Directory> getApplicationSupportDirectory() async=>supportDirectory!;
Future<Directory> getApplicationDocumentsDirectory() async=>supportDirectory!;
Future<Directory> getTemporaryDirectory() async=>supportDirectory!;
""")
write("campaign.dart","""import 'dart:convert';
import 'dart:io';
import 'package:path_provider/path_provider.dart' as host;
import 'package:flutter/services.dart' show rootBundle;
import 'package:quran_library/src/tasmee/core/services/tasmee_reference_store.dart';
import 'package:quran_library/src/tasmee/engine/sherpa_zipformer_engine.dart';
Future<void> main(List<String> args) async {
  rootBundle.library=Directory(args[0]);
  final state=await Directory.systemTemp.createTemp('haafidh-zipformer-');
  host.supportDirectory=state;
  final engine=SherpaZipformerEngine(modelPath:File('model.onnx').absolute.path);
  await engine.initialize();
  if(!await engine.isHealthy()) throw StateError('Engine unavailable');
  final rows=jsonDecode(await File('manifest.json').readAsString()) as List;
  final result=<Map<String,dynamic>>[];
  try{
    for(final row in rows){
      final int ayah=row['ayah'] as int;
      final range=TasmeeReferenceStore.instance.buildRange([(suraIdx:2,ayaIdx:ayah)]);
      if(range==null) throw StateError('Invalid reference');
      final data=await File('corpus/'+row['id']+'.wav').readAsBytes();
      final watch=Stopwatch()..start();
      final r=await engine.correctRecitation(wavBytes:data,range:range);
      watch.stop();
      result.add({'case':row,'elapsedMs':watch.elapsedMilliseconds,'hasMatch':r.hasMatch,
        'errors':[for(final e in r.errors) {'type':e.errorType,'operation':e.speechErrorType,
          'surah':e.suraIdx,'ayah':e.ayaIdx,'word':e.wordIdx==null?null:e.wordIdx!+1,
          'wordText':e.wordText,'uthmaniPos':e.uthmaniPos,
          'expected':e.expectedPh,'predicted':e.predictedPh}]});
      await File(args[1]).writeAsString(const JsonEncoder.withIndent('  ').convert(
        {'mapReads':rootBundle.mapReads,'cases':result}));
    }
    if(Platform.environment['HAAFIDH_WORD_MAP']=='1'&&rootBundle.mapReads<1) throw StateError('Official word map was not loaded');
    if(Platform.environment['HAAFIDH_WORD_MAP']=='0'&&rootBundle.mapReads!=0) throw StateError('Baseline unexpectedly loaded word map');
  }finally{await state.delete(recursive:true);}
}
""")
paths["flutter"]=ROOT/"host/flutter"; paths["path_provider"]=ROOT/"host/path_provider"
# The Linux package supplies the native FFI libraries, not a second Dart engine.
lib=paths["sherpa_onnx_linux"]/"linux/x64"
assert lib.is_dir(),str(lib)
config={"configVersion":2,"packages":[dict(name=n,rootUri=p.as_uri()+"/",packageUri="lib/",languageVersion="3.3") for n,p in paths.items()]}
(ROOT/"host-packages.json").write_text(json.dumps(config))
(ROOT/"provenance.json").write_text(json.dumps({"versions":{**packages,"quran_library":"5.1.0-source"},"quranLibraryCommit":UPSTREAM,"liveBaseline":BASELINE,"modelSha256":sha(model),"officialWordMapSha256":sha(wordmap),"mp3Sha256":audiohash},indent=2))
for mode in ["0","1"]:
    run("dart","--packages=host-packages.json","campaign.dart",str(paths["quran_library"]),f"results-{mode}.json",env={**os.environ,"LD_LIBRARY_PATH":str(lib),"HAAFIDH_WORD_MAP":mode})
def score(path):
    data=json.loads(P(path).read_text()); cases=data["cases"];assert len(cases)==22
    scores={}
    for kind in ["voyelle","lettre"]:
        subset=[c for c in cases if c["case"]["kind"]==kind]
        correct=wrong=miss=false=0
        for c in subset:
            es=[e for e in c["errors"] if (e["type"]=="tashkeel" if kind=="voyelle" else e["type"]=="normal" and e["operation"]=="replace" and {e["expected"],e["predicted"]} in [{"تَ","يَ"},{"ت","ي"}])]
            if not c["case"]["edited"]: false+=bool(es);continue
            if any(e["word"]==c["case"]["word"] and e["surah"]==2 and e["ayah"]==c["case"]["ayah"] for e in es):correct+=1
            elif es:wrong+=1
            else:miss+=1
        scores[kind]={"exact":correct,"wrongLocation":wrong,"missed":miss,"controlsWithAlerts":false}
    return {"mapReads":data["mapReads"],"scores":scores}
out={"withoutMap":score("results-0.json"),"withMap":score("results-1.json"),"note":"Diagnostic on the same limited edited public corpus; no category automatically enabled."}
(ROOT/"comparison.json").write_text(json.dumps(out,indent=2));print(json.dumps(out,indent=2))
