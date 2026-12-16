// Probe only: actual MIT-licensed upstream files are fetched at a pinned
// commit by the audit workflow. No V3 acoustic model and no new scoring rule.
import 'dart:convert';
import 'dart:io';
import 'quran_units.dart';
import 'quran_reference.dart';
import 'phoneme_aligner.dart';
import 'range_tracker.dart';
import 'error_detector.dart';
import 'final_reconciliation.dart';
import 'tasmee_error_kind.dart';

QuranUnit unit(int id) => QuranUnit(symbol: '$id', id: id, letter: '$id', coreRepeat: 1);
List<QuranUnit> units(dynamic seq) => (seq as List).cast<int>().map(unit).toList();
QuranReferenceRange rangeOf(List<dynamic> anchors) {
  final groups = <String,List<dynamic>>{};
  for (final a in anchors) {
    final key = "${a['surah']}:${a['ayah']}";
    groups.putIfAbsent(key, () => []).add(a);
  }
  final verses = groups.entries.map((entry) {
    final words = entry.value;
    final us = <QuranUnit>[];
    final idx = <int>[];
    for (var w=0; w<words.length; w++) {
      if (words[w]['word'] != w+1) throw StateError('Noncanonical word index');
      final part = units(words[w]['units']);
      us.addAll(part);
      idx.addAll(List.filled(part.length,w));
    }
    final labels = List.generate(words.length,(w)=>"${entry.key}:${w+1}");
    return QuranReferenceVerse(verseKey: entry.key, uthmani: labels.join(' '),
      phonemeString: '', phonemeWords: labels, uthmaniWords: labels,
      units: us, unitWordIdx: idx);
  }).toList();
  return QuranReferenceRange.fromVerses(verses)!;
}
String key(int v,int w) => '$v:$w';

Map<String,dynamic> evaluate(QuranReferenceRange r,List<QuranUnit> pred,{List<int> basmala=const []}) {
  final raw = alignUnits(r.units,pred);
  // Inspect actual inserted runs before upstream trimming. A match with the
  // canonical basmala is an explanatory observation, not a deletion policy.
  final insertionRuns=<List<int>>[];
  var run=<int>[];
  for(final op in raw) {
    if(op.type=='insert') {
      run.add(pred[op.predIdx].id);
    } else if(run.isNotEmpty) {
      insertionRuns.add(run);run=<int>[];
    }
  }
  if(run.isNotEmpty) insertionRuns.add(run);
  var exactBasmalaOccurrences=0;
  if(basmala.isNotEmpty) {
    for(final seq in insertionRuns) {
      for(var i=0;i+basmala.length<=seq.length;i++) {
        if(List.generate(basmala.length,(j)=>seq[i+j]==basmala[j]).every((x)=>x)) {
          exactBasmalaOccurrences++;i+=basmala.length-1;
        }
      }
    }
  }
  final ops = dropLeadingDeletes(dropTrailingUnmatched(dropLeadingInserts(raw)));
  final stats = computeUnitStats(ops);
  final matches = <int>{for(final op in ops) if(op.type=='match') op.refIdx};
  final exact = r.wordSpans.where((s)=>List.generate(s.endUnit-s.startUnit+1,
      (i)=>s.startUnit+i).every(matches.contains)).length;
  final covered = matchedSpansFromOps(ops,r);
  final candidates = buildErrorsFromUnitAlignment(ops:ops,refUnits:r.units,
      predUnits:pred,wordAt:r.wordAt,spanOfUnit:r.spanOfUnit);
  final missing = r.wordSpans.where((s)=>!List.generate(s.endUnit-s.startUnit+1,
      (i)=>s.startUnit+i).any(matches.contains)).map((s)=>key(s.verseIdx,s.wordIdx)).toList();
  return {'matches':stats.matches,'insertions':stats.insertions,'deletions':stats.deletions,
    'replacements':stats.replacements,'covered':covered.length,'full_exact':exact,
    'last_covered':covered.any((s)=>s.verseIdx==r.wordSpans.last.verseIdx&&s.wordIdx==r.wordSpans.last.wordIdx),
    'no_exact_match_words':missing,'raw_heekma_candidates':candidates.length,
    'not_full_exact_words':r.wordSpans.where((s)=>!List.generate(s.endUnit-s.startUnit+1,(i)=>s.startUnit+i).every(matches.contains)).map((s)=>key(s.verseIdx,s.wordIdx)).toList(),
    'repeat_candidates':candidates.where((e)=>e.isWordRepeat==true).length,
    'raw_insertions_before_trimming':raw.where((o)=>o.type=='insert').length,
    'exact_basmala_occurrences_in_insert_runs':exactBasmalaOccurrences,
    'insert_run_lengths':insertionRuns.map((s)=>s.length).toList(),
    'raw_deletions_before_trimming':raw.where((o)=>o.type=='delete').length,
    'nonmatching_units':ops.where((o)=>o.type!='match').map((o)=>{
        'kind':o.type,
        'word':o.refIdx<0?null:r.wordAt(o.refIdx),
        'expected_id':o.refIdx<0?null:r.units[o.refIdx].id,
        'observed_id':o.predIdx<0?null:pred[o.predIdx].id
    }).toList()};
}

Map<String,dynamic> live(QuranReferenceRange r,List<dynamic> snapshots,{bool canonicalPrefixes=false}) {
  final completed = <String,String>{};
  final endIndices = {for(final s in r.wordSpans) key(s.verseIdx,s.wordIdx):s.endUnit};
  var prefixLength=0, premature=0, revisions=0;
  List<int> previous=[];
  final tracker = RangeLiveTracker(range:r,onWordDone:(v,w,kind,mistake){
    final k=key(v,w);
    completed[k]=kind.name;
    if(canonicalPrefixes && endIndices[k]!>=prefixLength) premature++;
  });
  for(final snapshot in snapshots) {
    final ids=(snapshot as List).cast<int>();
    prefixLength=ids.length;
    if(ids.length<previous.length ||
      List.generate(previous.length,(i)=>i).any((i)=>i>=ids.length||ids[i]!=previous[i])) {
      revisions++;
      // The unmodified upstream tracker accepts append-only observations.
      // Do not feed an incompatible revision as if it were append-only.
      break;
    }
    tracker.onUnits(ids.map(unit).toList());
    previous=ids;
  }
  return {'callbacks':completed.length,'correct_labels':completed.values.where((v)=>v=='correct').length,
    'last_callback':completed.containsKey(key(r.wordSpans.last.verseIdx,r.wordSpans.last.wordIdx)),
    'stable_prefix_revisions':revisions,'premature_callbacks':premature};
}

void main(List<String> args) {
  final data=jsonDecode(File(args.single).readAsStringSync()) as Map<String,dynamic>;
  print(jsonEncode({'model':data['model'],'build':data['build'],'calibration':data['calibration']}));
  for(final c in data['cases']) {
    final r=rangeOf(c['anchors']);
    final obs=units(c['final']);
    final origin=c['origin']??'real_public_audio';
    print(jsonEncode({'origin':origin,'case':c['name'],'kind':c['kind'],'words':r.wordCount,
      'reference_units':r.units.length,'observed_units':obs.length,'audio_ms':c['audio_ms'],'geometry':c['geometry'],
      'final_alignment':evaluate(r,obs,basmala:(data['basmalaUnits'] as List? ?? []).cast<int>()),'live_tracker':origin=='published_acoustic_heads'?null:live(r,c['snapshots'])}));
    if(origin=='published_acoustic_heads'||r.wordCount<12) continue;
    final ids=r.units.map((u)=>u.id).toList();
    final prefix=List.generate(ids.length+1,(i)=>ids.sublist(0,i));
    final mid=r.wordSpans.length~/2;
    final target=r.wordSpans[mid];
    final before=r.wordSpans[mid-2];
    final after=r.wordSpans[mid-1];
    final extra=ids.sublist(before.startUnit,after.endUnit+1);
    final omitted=List<int>.of(ids)..removeRange(target.startUnit,target.endUnit+1);
    final repeated=List<int>.of(ids)..insertAll(target.startUnit,extra);
    final partial=ids.sublist(0,target.startUnit);
    final replacement=List<int>.of(ids)..replaceRange(target.startUnit,target.endUnit+1,extra);
    for(final e in {'clean':ids,'silence':<int>[],'partial':partial,'omit_word':omitted,
        'repeat_two_words':repeated,'replace_word':replacement}.entries) {
      final s=List.generate(e.value.length+1,(i)=>e.value.sublist(0,i));
      print(jsonEncode({'reference_token_fixture':e.key,'case':c['name'],'target':key(target.verseIdx,target.wordIdx),
        'final_alignment':evaluate(r,e.value.map(unit).toList()),
        'live_tracker':live(r,s,canonicalPrefixes:e.key=='clean'||e.key=='partial')})); 
    }
    final check=live(r,prefix,canonicalPrefixes:true);
    final clean=evaluate(r,r.units);
    if(clean['full_exact']!=r.wordCount) throw StateError('Identity alignment failed');
    if(check['stable_prefix_revisions']!=0) throw StateError('Identity prefix failed');
    // Known upstream tail tolerance / lexical heuristics are not acceptance
    // criteria for a learner verdict. Metrics above expose them, not hide them.
    print('HAAFIDH_HEEKMA_PORTABILITY_REPLAY_COMPLETE_NOT_LEARNER_ACCEPTANCE');
  }
}
