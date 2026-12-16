import 'package:flutter_test/flutter_test.dart';
import 'package:quran_tarteel/quran_tarteel.dart';
import '../lib/carryover_port.dart';

void main() {
  test('preserve upstream word location and all diagnostics', () {
    final native = WordMatchedEvent(
      wordId: 2, surah: 1, ayah: 2, wordInAyah: 0,
      verdict: WordEvaluationVerdict.tajweedWarning,
      score: .8, cleanAsr: 'x', expectedPhonemes: 'y',
      startTimestamp: .1, endTimestamp: .3,
      tajweedErrors: const [
        ReciterError(errorType: ErrorCategory.normal,
          speechErrorType: SpeechErrorType.replace,
          expectedPh: 'y', predictedPh: 't'),
        ReciterError(errorType: ErrorCategory.tashkeel,
          speechErrorType: SpeechErrorType.replace,
          expectedPh: 'a', predictedPh: 'i'),
      ],
    );
    final out = encodeNativeWord(native);
    expect(out['location'], {'surah': 1, 'ayah': 2, 'word': 1});
    expect(out['sourceWordIndex'], 0);
    expect(out['verdict'], 'tajweedWarning');
    expect(out['score'], .8);
    final errors = out['errors'] as List;
    expect(errors.length, 2);
    expect(errors[0]['category'], 'normal');
    expect(errors[0]['operation'], 'replace');
    expect(errors[1]['category'], 'tashkeel');
    expect(errors[1]['expectedPh'], 'a');
    expect(errors[1]['predictedPh'], 'i');
  });

  test('native skip remains skip, not an invented confirmation', () {
    final native = WordMatchedEvent(
      wordId: 4, surah: 1, ayah: 3, wordInAyah: 1,
      verdict: WordEvaluationVerdict.skipped, cleanAsr: '',
      expectedPhonemes: 'abc',
      tajweedErrors: const [
        ReciterError(errorType: ErrorCategory.normal,
          speechErrorType: SpeechErrorType.delete,
          expectedPh: 'abc', predictedPh: ''),
      ],
    );
    final out = encodeNativeWord(native);
    expect(out['location'], {'surah': 1, 'ayah': 3, 'word': 2});
    expect(out['verdict'], 'skipped');
    expect(out.containsKey('confirmed'), isFalse);
  });

  test('select only existing upstream presets; no thresholds changed', () {
    const defaults = TrackerConfig();
    expect(defaults.matchingStrictness, MatchingStrictness.normal);
    expect(haafidhMatchingStrictness(null), MatchingStrictness.normal);
    expect(haafidhMatchingStrictness('hard'), MatchingStrictness.normal);
    expect(haafidhMatchingStrictness('easy'), MatchingStrictness.easy);
    expect(haafidhMatchingStrictness('normal'), MatchingStrictness.normal);
    for (final preset in [MatchingStrictness.easy, MatchingStrictness.normal]) {
      final config = defaults.copyWith(matchingStrictness: preset);
      expect(config.policy, MatchingPolicy.fromStrictness(preset));
      expect(config.tajweed, defaults.tajweed);
      expect(config.recitationSpeed, defaults.recitationSpeed);
    }
  });
}
