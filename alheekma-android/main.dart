// Adapter only. Recognition, alignment, and error detection are Quran Library.
import 'dart:convert';
import 'native_session_port.dart';
import 'dart:typed_data';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:quran_library/src/tasmee/core/services/tasmee_reference_store.dart';
import 'package:quran_library/src/tasmee/engine/live_recitation_engine.dart';
import 'package:quran_library/src/tasmee/engine/final_reconciliation.dart';
import 'package:quran_library/src/tasmee/engine/models/muaalem_config.dart';
import 'package:quran_library/src/tasmee/engine/models/recitation_result.dart';
import 'package:quran_library/src/tasmee/engine/quran_reference.dart';
import 'package:quran_library/src/tasmee/engine/quran_units.dart';
import 'package:quran_library/src/tasmee/engine/sherpa_zipformer_engine.dart';
import 'package:quran_library/src/tasmee/engine/tasmee_error_kind.dart';

const channel = MethodChannel('haafidh/alheekma/v1');
typedef WordIndex = ({int verseIdx, int wordIdx});
typedef Json = Map<String, Object?>;

/// Conservative display projection of the native completion callback.
/// The official range tracker counts every marked unit (insert/delete/replace).
/// An insertion with fewer marked units than reference units cannot by itself
/// justify hiding the whole completed word. Never treat a fully deleted word
/// or a current-word callback as verified coverage. Final coverage is supplied
/// separately by the native alignment and is not changed here.
bool nativeCompletionHasCoverage(
  TasmeeErrorKind kind, TasmeeWordMistake? mistake, int unitCount,
) {
  if (unitCount <= 0) return false;
  if (kind == TasmeeErrorKind.correct) return true;
  if (mistake == null) return false;
  if (mistake.errorType == 'replace') return true;
  return (mistake.errorType == 'delete' || mistake.errorType == 'insert') &&
      mistake.wrongUnits > 0 && mistake.wrongUnits < unitCount;
}

/// Exact Quran verse coordinates supplied by Haafidh's verified page geometry.
/// The ordered list is consumed unchanged by Hikma's existing page-range API.
List<({int suraIdx, int ayaIdx})> nativePageVerseKeys(Object? raw) {
  if (raw is! List || raw.isEmpty) throw PlatformException(code: 'invalid_page_reference');
  final result = <({int suraIdx, int ayaIdx})>[];
  for (final item in raw) {
    if (item is! Map || item['surah'] is! int || item['ayah'] is! int) {
      throw PlatformException(code: 'invalid_page_reference');
    }
    final s = item['surah'] as int, a = item['ayah'] as int;
    if (s < 1 || s > 114 || a < 1 || a > 286) {
      throw PlatformException(code: 'invalid_page_reference');
    }
    if (result.isNotEmpty) {
      final prev = result.last;
      if (!((s == prev.suraIdx && a == prev.ayaIdx + 1) ||
            (s == prev.suraIdx + 1 && a == 1))) {
        throw PlatformException(code: 'invalid_page_reference');
      }
    }
    result.add((suraIdx: s, ayaIdx: a));
  }
  return result;
}

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  final voice = VoiceSession();
  channel.setMethodCallHandler(voice.call);
  channel.invokeMethod<void>('ready');
}

class VoiceSession {
  final _native = NativeSessionPort();
  bool _nativeCapture = false;
  SherpaZipformerEngine? _engine; // deterministic PCM fixture only
  QuranReferenceRange? _range;
  bool _busy = false;
  Future<Object?>? _command;
  final _completedWords = <WordIndex>{};
  final _nativeEvents = <Json>[];
  int? _generation;
  List<int> _retryTargets = const [];
  double _retryMinimum = .70;
  final _reported = <WordIndex>{};
  final _nativeSubstitutions = <WordIndex>{};
  final _provisional = <WordIndex, Json>{};
  final _pendingReports = <String, Json>{};

  Future<Object?> call(MethodCall call) async {
    // Serialize shutdown with an outstanding native start/pause/stop.
    if (call.method == 'close' && _command != null) {
      try { await _command; } catch (_) {}
    }
    if (_busy) throw PlatformException(code: 'busy');
    _busy = true;
    final command = _execute(call);
    _command = command;
    try { return await command; } finally { _command = null; _busy = false; }
  }

  Future<Object?> _execute(MethodCall call) async {
    try {
      final args = Map<Object?, Object?>.from(call.arguments as Map);
      switch (call.method) {
        case 'start':
          await _start(args, nativeCapture: true);
          return null;
        case 'startFixture':
          await _start(args, nativeCapture: false);
          return null;
        case 'pause':
          if (!_nativeCapture) throw PlatformException(code: 'not_native');
          await _native.pause();
          return null;
        case 'frame':
          if (_nativeCapture) throw PlatformException(code: 'native_owns_pcm');
          return jsonEncode(await _frame(args['pcm'] as Uint8List));
        case 'resume':
          if (_range == null) throw PlatformException(code: 'closed_take');
          if (_nativeCapture) { await _native.resume(); }
          else { _engine!.onLiveResumed(); }
          return null;
        case 'end':
          return jsonEncode(await _end());
        case 'close':
          await _native.close();
          _dispose();
          return null;
        default:
          throw MissingPluginException();
      }
    } on PlatformException {
      rethrow;
    } catch (_) {
      throw PlatformException(code: 'invalid_voice_operation');
    }
  }

  Future<void> _start(Map<Object?, Object?> args, {required bool nativeCapture}) async {
    if (_range != null) throw PlatformException(code: 'open_take');
    final passage =
        jsonDecode(args['passage'] as String) as Map<String, dynamic>;
    final surah = passage['surah'] as int;
    final first = passage['fromAyah'] as int;
    final last = passage['toAyah'] as int;
    if (surah < 1 || surah > 114 || first < 1 || last < first || last > 286) {
      throw PlatformException(code: 'invalid_reference');
    }
    _nativeCapture = nativeCapture;
    _generation = args['generation'] as int?;
    final targets = passage['retryWords'];
    _retryTargets = nativeCapture && !passage.containsKey('pageVerses') && first == last && targets is List
        ? targets.whereType<int>().map((word) => word - 1).toList()
        : const [];
    _retryMinimum = switch (passage['retrySeverity']) {
      'balanced' => .75,
      'strict' => .85,
      _ => .70,
    };
    final model = args['model'] as String;
    if (nativeCapture) {
      await _native.initialize(model);
    } else {
      _engine ??= SherpaZipformerEngine(modelPath: model);
      await _engine!.initialize();
    }
    final verses = passage.containsKey('pageVerses')
        ? nativePageVerseKeys(passage['pageVerses'])
        : [for (var ayah = first; ayah <= last; ayah++) (suraIdx: surah, ayaIdx: ayah)];
    final fullRange = TasmeeReferenceStore.instance.buildRange(verses);
    if (fullRange == null || fullRange.verses.length != verses.length) {
      throw PlatformException(code: 'invalid_reference');
    }
    if (_retryTargets.isNotEmpty && _retryTargets.length != 1) {
      throw PlatformException(code: 'invalid_retry_reference');
    }
    final range = _retryTargets.isEmpty ? fullRange :
        QuranReferenceRange.fromWordWithContext(fullRange.verses.single, _retryTargets.single);
    if (range == null) throw PlatformException(code: 'invalid_retry_reference');
    _range = range;
    final unitCounts = {
      for (final span in range.wordSpans)
        (verseIdx: span.verseIdx, wordIdx: span.wordIdx):
          span.endUnit - span.startUnit + 1,
    };
    _completedWords.clear();
    _nativeEvents.clear();
    _reported.clear();
    void current(int verse, int word) {
      _nativeEvents.add({
        'event': 'current',
        'location': _coordinate((verseIdx: verse, wordIdx: word)),
      });
      if (nativeCapture) _deliverNativeEvents();
    }
    void completed(int verse, int word, TasmeeErrorKind kind, TasmeeWordMistake? mistake) {
        final index = (verseIdx: verse, wordIdx: word);
        final units = unitCounts[index];
        if (units == null) return;
        // A phonetic remark is not proof that the word was skipped.
        // Use the official completion and error-unit evidence independently
        // of the diagnostic kind. Final coverage remains matchedWordSpans.
        final covered = nativeCompletionHasCoverage(kind, mistake, units);
        _nativeEvents.add({
          'event': 'completed',
          'covered': covered,
          'location': _coordinate(index),
          'kind': kind.name,
          if (mistake != null) ...{
            'operation': mistake.errorType,
            'wrongUnits': mistake.wrongUnits,
            'expectedSymbol': mistake.expectedSymbol,
            'predictedSymbol': mistake.predictedSymbol,
          },
        });
        // A completed callback can describe a fully skipped word. Only
        // covered words go through the compatibility position channel.
        if (nativeCapture ? covered :
            (kind != TasmeeErrorKind.normal && mistake?.errorType != 'delete')) {
          _completedWords.add(index);
        }
        if (kind == TasmeeErrorKind.normal && mistake?.errorType == 'replace') {
          _nativeSubstitutions.add(index);
        }
        if (kind == TasmeeErrorKind.normal &&
            (mistake?.errorType == 'replace' || mistake?.errorType == 'delete')) {
          final location = _coordinate(index);
          // A native unit mismatch is not a confirmed lexical mistake.
          // Expose only a neutral indication after the next word corroborates the boundary.
          final category = mistake?.errorType == 'delete' ? 'omitted_word' : 'wrong_word';
          _provisional[index] = {
            'type': 'checker',
            'id': _reportId(category, location),
            'occurrence': 1,
            'state': 'uncertain',
            'errorClass': category,
            'location': location,
            'wordIndex': index,
          };
        }
        if (nativeCapture) _deliverNativeEvents();
    }
    if (nativeCapture && _retryTargets.isNotEmpty) {
      await _native.startRetry(range: range, onReady: () {
        channel.invokeMethod<void>('events', jsonEncode([{
          'type': 'native_retry_ready', 'generation': _generation,
        }]));
      });
    } else if (nativeCapture) {
      await _native.start(range: range, onWordDone: completed,
        onRangeWord: current, onRangeComplete: () {}, onEndpoint: () {});
    } else {
      _engine!.startLive(range: range, onRangeWord: current, onWordDone: completed);
    }
  }

  // Only native coordinates and the existing Haafidh display events cross
  // the channel. The official recorder feeds the official engine directly.
  void _deliverNativeEvents() {
    final events = _positions(_completedWords.where(_reported.add));
    final hasNewObservation = events.isNotEmpty;
    _completedWords.clear();
    if (_nativeEvents.isNotEmpty) {
      events.insert(0, {
        'type': 'native_words', 'phase': 'live', 'generation': _generation,
        'words': _nativeEvents.toList(),
      });
      _nativeEvents.clear();
    }
    if (hasNewObservation && _provisional.isNotEmpty) {
      final spans = _range!.wordSpans;
      for (var i = 1; i + 1 < spans.length; i++) {
        final current = spans[i];
        final key = (verseIdx: current.verseIdx, wordIdx: current.wordIdx);
        final issue = _provisional[key];
        if (issue == null) continue;
        if (_reported.contains(key)) {
          _provisional.remove(key);
          if (_pendingReports.remove(issue['id']) != null) {
            events.add(_wireReport(issue, 'resolved'));
          }
          continue;
        }
        final before = spans[i - 1], after = spans[i + 1];
        if (before.verseIdx != current.verseIdx || after.verseIdx != current.verseIdx ||
            !_reported.contains((verseIdx: before.verseIdx, wordIdx: before.wordIdx)) ||
            !_reported.contains((verseIdx: after.verseIdx, wordIdx: after.wordIdx))) continue;
        final id = issue['id'] as String;
        if (_pendingReports.containsKey(id)) continue;
        _pendingReports[id] = issue;
        events.add(_wireReport(issue));
      }
    }
    if (events.isNotEmpty) channel.invokeMethod<void>('events', jsonEncode(events));
  }

  Future<List<Json>> _frame(Uint8List bytes) async {
    if (_range == null ||
        bytes.isEmpty ||
        bytes.length > 262144 ||
        bytes.length.isOdd) {
      throw PlatformException(code: 'invalid_pcm');
    }
    final pcm = ByteData.sublistView(bytes);
    final samples = Float32List(bytes.length ~/ 2);
    for (var i = 0; i < samples.length; i++) {
      samples[i] = pcm.getInt16(i * 2, Endian.little) / 32768;
    }
    final compute = Stopwatch()..start();
    _engine!.feedPcm(samples);
    compute.stop();
    final events = _positions(_completedWords.where(_reported.add));
    _completedWords.clear();
    if (_nativeEvents.isNotEmpty) {
      events.insert(0, {
        'type': 'native_words',
        'phase': 'live',
        'generation': _generation,
        'decodeUs': compute.elapsedMicroseconds,
        'words': _nativeEvents.toList(),
      });
      _nativeEvents.clear();
    }
    return events;
  }

  Future<RecitationResult> _evaluate(LiveRecognitionFrame frame) => _engine!
      .evaluateLive(config: const MuaalemConfig(), range: _range, frame: frame);

  Set<WordIndex> _matched(RecitationResult result) {
    if (!result.hasMatch) return {};
    final range = _range!;
    final disputed = <WordIndex>{};
    for (final error in result.normalErrors) {
      if (error.isWordRepeat || error.uthmaniPos.isEmpty) continue;
      final span = range.spanOfUnit(error.uthmaniPos.first);
      if (span != null)
        disputed.add((verseIdx: span.verseIdx, wordIdx: span.wordIdx));
    }
    return result.matchedWordSpans
        .where((word) => !disputed.contains(word))
        .toSet();
  }

  Future<Json> _end() async {
    final range = _range;
    if (range == null) throw PlatformException(code: 'closed_take');
    try {
      final result = _nativeCapture
          ? await _native.stop()
          : await _evaluate(await _engine!.endLive());
      // Native verdicts and raw evidence travel independently of the
      // historical memorization reports.
      final verseIndices = {
        for (var i = 0; i < range.verses.length; i++) range.keyOfVerse(i): i,
      };
      final refs = <String, WordIndex>{};
      String keyOf(int verse, int word) {
        final key = '$verse:$word';
        refs[key] = (verseIdx: verse, wordIdx: word);
        return key;
      }

      final native = result.hasMatch
          ? reconcileFinalWordVerdicts(
              coveredSpans: result.matchedWordSpans,
              errors: result.errors,
              verseIndexOf: (surah, ayah) =>
                  verseIndices[(suraIdx: surah, ayaIdx: ayah)] ?? -1,
              keyOf: keyOf,
            )
          : <String, FinalWordVerdict>{};
      final credible = _matched(result);
      final nativeCovered = <WordIndex>{...result.matchedWordSpans};
      final observed = _reported.where(credible.contains).toSet();
      final lexicalReports = _memoryReports(range, result, observed);
      final fenced = <WordIndex>{
        for (final issue in lexicalReports)
          if (issue['errorClass'] == 'omitted_word' ||
              issue['errorClass'] == 'skipped_passage')
            issue['wordIndex'] as WordIndex,
      };
      final observedBounds = <int, ({int first, int last})>{};
      for (final word in observed) {
        final old = observedBounds[word.verseIdx];
        observedBounds[word.verseIdx] = (
          first: old == null || word.wordIdx < old.first
              ? word.wordIdx
              : old.first,
          last: old == null || word.wordIdx > old.last
              ? word.wordIdx
              : old.last,
        );
      }
      final upgraded = credible.where((word) {
        final bound = observedBounds[word.verseIdx];
        return !_reported.contains(word) &&
            nativeCovered.contains(word) &&
            !fenced.contains(word) &&
            bound != null &&
            word.wordIdx > bound.first &&
            word.wordIdx < bound.last;
      }).toSet();
      // The legacy fixture retains its bounded-upgrade projection.
      final matched = _nativeCapture
          ? {for (final entry in native.entries)
              if (nativeCovered.contains(refs[entry.key])) refs[entry.key]!}
          : ({..._reported, ...upgraded}..removeAll(fenced));
      final events = _positions(matched.where((w) => !_reported.contains(w)));
      final removed = _reported.where((w) => !matched.contains(w)).toList();
      if (removed.isNotEmpty) {
        events.add({
          'type': 'position',
          'state': 'locked',
          'withdrawn': removed.map(_coordinate).toList(),
        });
      }
      final verdicts = [
        for (final entry in native.entries)
          {
            'location': _coordinate(refs[entry.key]!),
            'correct': entry.value.correct,
            'covered': nativeCovered.contains(refs[entry.key]),
            'kind': entry.value.errorKind?.name,
          },
      ];
      events.add({
        'type': 'native_final',
        'phase': 'final',
        'generation': _generation,
        'available': result.hasMatch,
        // Forward only the presence of a decoded non-silence native unit; never
        // persist predicted phonemes or audio, and do not invent an acoustic threshold.
        'hasSpeechEvidence': (result.predictedPhonemes ?? '').split(RegExp(r'\s+')).any((symbol) {
          final unit = TasmeeReferenceStore.instance.lexicon?.bySymbol[symbol];
          return unit != null && !unit.isSilence;
        }),
        if (result.hasMatch && _retryTargets.isNotEmpty)
          'retryAccepted': _retryTargets.every((word) =>
              isContextWordRetryAcceptable(
                result,
                targetWordIdx: word,
                targetUnitCount: range.wordUnitCount(word),
                minAccuracy: _retryMinimum,
              )),
      });
      for (var i = 0; i < verdicts.length; i += 128) {
        events.add({
          'type': 'native_final',
          'phase': 'final',
          'generation': _generation,
          'words': verdicts.skip(i).take(128).toList(),
        });
      }
      for (var index = 0; result.hasMatch && index < result.errors.length; index++) {
        events.add({
          'type': 'native_diagnostic',
          'phase': 'final',
          'generation': _generation,
          'diagnostic': {
            ..._diagnostic(result.errors[index]),
            'occurrence': index,
            'generation': _generation,
            'phase': 'final',
          },
        });
      }
      final lexicalObserved = _nativeCapture
          ? {for (final entry in native.entries)
              if (nativeCovered.contains(refs[entry.key]) &&
                  entry.value.errorKind != TasmeeErrorKind.normal)
                refs[entry.key]!}
          : matched;
      final reports = _memoryReports(range, result, lexicalObserved);
      _updateReports(reports, events, lexicalObserved, finalizing: true);
      return {'events': events, 'reports': reports};
    } finally {
      _dispose();
    }
  }

  Json _diagnostic(RecitationError error) {
    Json rule(TajweedRule value) => {
      'nameAr': value.nameAr,
      'nameEn': value.nameEn,
      'goldenLen': value.goldenLen,
      'correctnessType': value.correctnessType,
      'tag': value.tag,
    };
    // Presentation-only enrichment, after native evaluation. Use the official
    // lexicon, not a second phonetic parser or an acoustic verdict.
    final store = TasmeeReferenceStore.instance;
    Json? unit(String? symbol) {
      if (symbol == null || symbol.isEmpty) return null;
      final QuranUnit? u = store.lexicon?.bySymbol[symbol];
      if (u == null || u.isSilence) return null;
      return {
        'letter': u.letter, 'haraka': u.haraka,
        'harakaOnly': u.isHarakaOnly, 'shadda': u.isShadda,
        'madd': u.isMadd, 'ghunnah': u.ghunna,
        'qalqalah': u.qalqalah, 'ikhfaa': u.ikhfaa,
      };
    }
    Json? evidence, expectedUnit, detectedUnit;
    // A missing/invalid optional reference must never discard a native result.
    try {
    expectedUnit = unit(error.expectedPh);
    detectedUnit = unit(error.predictedPh);
    final surah = error.suraIdx, ayah = error.ayaIdx, word = error.wordIdx;
    if (surah != null && ayah != null && word != null) {
      final verse = store.reference?.getReference(suraIdx: surah, ayaIdx: ayah);
      if (verse != null && word >= 0 && word < verse.uthmaniWords.length) {
        final tokens = [
          for (var i = 0; i < verse.units.length; i++)
            if (verse.unitWordIdx[i] == word) verse.units[i].symbol,
        ];
        evidence = {
          'word': verse.uthmaniWords[word],
          'expectedUnitInWord': tokens.contains(error.expectedPh),
          'reference': 'Quran-Lab',
        };
      }
    }
    } catch (_) {
      evidence = null;
    }
    return {
      'expectedUnit': expectedUnit,
      'detectedUnit': detectedUnit,
      'referenceEvidence': evidence,
      'kind': error.errorType,
      'operation': error.speechErrorType,
      'uthmaniPos': error.uthmaniPos,
      'phPos': error.phPos,
      'expectedSymbol': error.expectedPh,
      'predictedSymbol': error.predictedPh,
      'expectedLen': error.expectedLen,
      'predictedLen': error.predictedLen,
      'wordText': error.wordText,
      // The upstream withPosition copy can drop the repeat flag.
      'isWordRepeat': error.isWordRepeat ? true : null,
      'location': {
        'surah': error.suraIdx,
        'ayah': error.ayaIdx,
        'word': error.wordIdx == null ? null : error.wordIdx! + 1,
      },
      'refRules': error.refTajweedRules.map(rule).toList(),
      'insertedRules': error.insertedTajweedRules.map(rule).toList(),
      'replacedRules': error.replacedTajweedRules.map(rule).toList(),
      'missingRules': error.missingTajweedRules.map(rule).toList(),
    };
  }

  void _dispose() {
    _nativeCapture = false;
    _engine?.dispose();
    _engine = null;
    _range = null;
    _completedWords.clear();
    _nativeEvents.clear();
    _reported.clear();
    _nativeSubstitutions.clear();
    _provisional.clear();
    _pendingReports.clear();
  }

  String _reportId(String category, Json location) =>
      "$category:${location['surah']}:${location['ayah']}:${location['word']}";

  List<Json> _memoryReports(
    QuranReferenceRange range,
    RecitationResult result,
    Set<WordIndex> observed,
  ) {
    if (!result.hasMatch) return [];
    final reports = _omissions(range, result, observed);
    // Never classify a consonant or a vowel disagreement as an entire word
    // substitution. Require the official tracker and full-unit replacement
    // in the official range alignment, with actual observations on both sides.
    final replacementUnits = <int>{
      for (final error in result.normalErrors)
        if (error.speechErrorType == 'replace' && error.uthmaniPos.isNotEmpty)
          error.uthmaniPos.first,
    };
    final spans = range.wordSpans;
    WordIndex index(QuranRangeWordSpan span) =>
        (verseIdx: span.verseIdx, wordIdx: span.wordIdx);
    if (replacementUnits.isNotEmpty && _nativeSubstitutions.isNotEmpty) {
      for (var i = 1; i + 1 < spans.length; i++) {
        final span = spans[i];
        final word = index(span);
        if (!_nativeSubstitutions.contains(word) ||
            observed.contains(word) ||
            !observed.contains(index(spans[i - 1])) ||
            !observed.contains(index(spans[i + 1])))
          continue;
        // A one-unit word cannot distinguish lexical from phonetic replacement.
        if (span.startUnit == span.endUnit) continue;
        var completelyReplaced = true;
        for (var unit = span.startUnit; unit <= span.endUnit; unit++) {
          if (!replacementUnits.contains(unit)) {
            completelyReplaced = false;
            break;
          }
        }
        if (!completelyReplaced) continue;
        final location = _coordinate(word);
        reports.add({
          'type': 'checker',
          'id': _reportId('wrong_word', location),
          'occurrence': 1,
          'state': 'uncertain',
          'errorClass': 'wrong_word',
          'location': location,
          'wordIndex': word,
        });
      }
    }
    // Tagged upstream insertions lose their isWordRepeat flag at withPosition.
    // Without positive evidence of an added *word*, do not report an insertion.
    final locations = {
      for (final report in reports) jsonEncode(report['location']),
    };
    for (final skipped in _verseGaps(range, observed)) {
      if (locations.add(jsonEncode(skipped['location']))) reports.add(skipped);
    }
    return reports;
  }

  Json _wireReport(Json issue, [String? state]) => {
    for (final entry in issue.entries)
      if (entry.key != 'wordIndex') entry.key: entry.value,
    if (state != null) 'state': state,
  };

  void _updateReports(
    List<Json> reports,
    List<Json> events,
    Set<WordIndex> observed, {
    bool finalizing = false,
  }) {
    final current = {for (final issue in reports) issue['id'] as String: issue};
    for (final entry in _pendingReports.entries.toList()) {
      if (current.containsKey(entry.key)) continue;
      final word = entry.value['wordIndex'] as WordIndex;
      if (observed.contains(word) || finalizing) {
        events.add(
          _wireReport(
            entry.value,
            observed.contains(word) ? 'resolved' : 'withdrawn',
          ),
        );
        _pendingReports.remove(entry.key);
      }
    }
    for (final entry in current.entries) {
      if (_pendingReports[entry.key]?['state'] != entry.value['state']) {
        events.add(_wireReport(entry.value));
      }
      _pendingReports[entry.key] = entry.value;
    }
    if (finalizing) {
      for (var i = 0; i < reports.length; i++) {
        reports[i] = _wireReport(reports[i]);
      }
    }
  }

  List<Json> _omissions(
    QuranReferenceRange range,
    RecitationResult result,
    Set<WordIndex> matched,
  ) {
    if (!result.hasMatch) return [];
    final deleted = <int>{
      for (final error in result.errors)
        if (error.speechErrorType == 'delete' && error.uthmaniPos.isNotEmpty)
          error.uthmaniPos.first,
    };
    if (deleted.isEmpty) return [];
    final spans = range.wordSpans;
    WordIndex index(QuranRangeWordSpan span) =>
        (verseIdx: span.verseIdx, wordIdx: span.wordIdx);
    bool isOmitted(QuranRangeWordSpan span) {
      if (matched.contains(index(span))) return false;
      for (var i = span.startUnit; i <= span.endUnit; i++) {
        if (!deleted.contains(i)) return false;
      }
      return true;
    }

    final reports = <Json>[];
    var cursor = 0;
    while (cursor < spans.length) {
      if (!isOmitted(spans[cursor])) {
        cursor++;
        continue;
      }
      final start = cursor;
      while (cursor < spans.length && isOmitted(spans[cursor])) {
        cursor++;
      }
      // Audio must identify both sides. Silence and an unfinished range are not omissions.
      if (start == 0 ||
          cursor == spans.length ||
          !matched.contains(index(spans[start - 1])) ||
          !matched.contains(index(spans[cursor]))) {
        continue;
      }
      final word = index(spans[start]);
      final location = _coordinate(word);
      final category = cursor - start == 1 ? 'omitted_word' : 'skipped_passage';
      reports.add({
        'type': 'checker',
        'id': _reportId(category, location),
        'occurrence': 1,
        'state': 'confirmed',
        'errorClass': category,
        'location': location,
        'wordIndex': word,
        'before': _coordinate(index(spans[start - 1])),
        'after': _coordinate(index(spans[cursor])),
      });
    }
    return reports;
  }

  List<Json> _verseGaps(QuranReferenceRange range, Set<WordIndex> observed) {
    final spans = range.wordSpans;
    WordIndex index(QuranRangeWordSpan span) =>
        (verseIdx: span.verseIdx, wordIdx: span.wordIdx);
    final observedVerses = observed.map((word) => word.verseIdx).toSet();
    final gaps = <Json>[];
    var cursor = 1;
    while (cursor < spans.length) {
      if (spans[cursor - 1].verseIdx == spans[cursor].verseIdx ||
          observedVerses.contains(spans[cursor].verseIdx) ||
          !observed.contains(index(spans[cursor - 1]))) {
        cursor++;
        continue;
      }
      final start = cursor;
      while (cursor < spans.length &&
          !observedVerses.contains(spans[cursor].verseIdx)) {
        cursor++;
      }
      if (cursor == spans.length || !observed.contains(index(spans[cursor])))
        continue;
      final word = index(spans[start]);
      final location = _coordinate(word);
      gaps.add({
        'type': 'checker',
        'id': _reportId('skipped_passage', location),
        'occurrence': 1,
        'state': 'uncertain',
        'errorClass': 'skipped_passage',
        'location': location,
        'wordIndex': word,
        'before': _coordinate(index(spans[start - 1])),
        'after': _coordinate(index(spans[cursor])),
      });
    }
    return gaps;
  }

  List<Json> _positions(Iterable<WordIndex> words) {
    final ordered = words.toList()
      ..sort((a, b) {
        final verse = a.verseIdx.compareTo(b.verseIdx);
        return verse == 0 ? a.wordIdx.compareTo(b.wordIdx) : verse;
      });
    return [
      for (final coordinate in ordered.map(_coordinate))
        {
          'type': 'position',
          'state': 'locked',
          'completedWord': true,
          'observed': [
            {
              'word': coordinate,
              'span': {'start': coordinate, 'end': coordinate},
            },
          ],
        },
    ];
  }

  Json _coordinate(WordIndex word) {
    final verse = _range!.keyOfVerse(word.verseIdx);
    return {
      'surah': verse.suraIdx,
      'ayah': verse.ayaIdx,
      'word': word.wordIdx + 1,
    };
  }
}
