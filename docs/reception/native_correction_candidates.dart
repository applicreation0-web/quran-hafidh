// Qualification-only adapter prototype, not yet wired into the APK.
// Verified API surface: Quran Library a292b6da4e74e6c1f7d8093b08b3c423a74d7c69.
// It copies native evidence, never decides whether a fault is Lahn Jali.
import 'package:quran_library/src/tasmee/engine/models/recitation_result.dart';
import 'package:quran_library/src/tasmee/engine/quran_reference.dart';

typedef NativeCandidate = Map<String, Object?>;

List<NativeCandidate> nativeCorrectionCandidates(
  QuranReferenceRange range,
  RecitationResult result,
  Set<({int verseIdx, int wordIdx})> observed,
) {
  if (!result.hasMatch || observed.isEmpty) return [];
  final out = <NativeCandidate>[];
  final seen = <String>{};
  for (final error in result.errors) {
    // No guessing an insertion anchor; no forced correction of hesitations.
    if (error.isWordRepeat ||
        error.uthmaniPos.length != 2 ||
        error.uthmaniPos.first < 0 ||
        error.uthmaniPos.last <= error.uthmaniPos.first) continue;
    final span = range.spanOfUnit(error.uthmaniPos.first);
    final end = range.spanOfUnit(error.uthmaniPos.last - 1);
    if (span == null || end == null ||
        span.verseIdx != end.verseIdx || span.wordIdx != end.wordIdx) continue;
    final index = (verseIdx: span.verseIdx, wordIdx: span.wordIdx);
    if (!observed.contains(index)) continue;
    final key = range.keyOfVerse(span.verseIdx);
    // Prefer the engine's explicit canonical location when available;
    // conflicting positions are not suitable for a learner-facing report.
    if ((error.suraIdx != null && error.suraIdx != key.suraIdx) ||
        (error.ayaIdx != null && error.ayaIdx != key.ayaIdx) ||
        (error.wordIdx != null && error.wordIdx != span.wordIdx)) continue;
    final rules = [
      ...error.refTajweedRules,
      ...error.insertedTajweedRules,
      ...error.replacedTajweedRules,
      ...error.missingTajweedRules,
    ];
    final identity = [
      key.suraIdx, key.ayaIdx, span.wordIdx, error.uthmaniPos.first,
      error.uthmaniPos.last, error.errorType, error.speechErrorType,
      error.expectedPh, error.predictedPh,
      rules.map((r) => r.nameEn).join('|'),
      error.expectedLen, error.predictedLen,
    ].join(':');
    if (!seen.add(identity)) continue;
    out.add({
      'location': {
        'surah': key.suraIdx, 'ayah': key.ayaIdx, 'word': span.wordIdx + 1,
      },
      'nativeType': error.errorType,
      'operation': error.speechErrorType,
      'referenceUnits': error.uthmaniPos,
      'expectedSymbol': error.expectedPh,
      'recognizedSymbol': error.predictedPh,
      'expectedLength': error.expectedLen,
      'recognizedLength': error.predictedLen,
      'nativeRules': [
        for (final rule in rules)
          {'ar': rule.nameAr, 'en': rule.nameEn,
           'goldenLength': rule.goldenLen},
      ],
      'status': 'qualification_only',
    });
  }
  return out;
}
