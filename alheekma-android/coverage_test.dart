import 'package:flutter_test/flutter_test.dart';
import 'package:quran_library/src/tasmee/engine/tasmee_error_kind.dart';
import '../lib/main.dart';

void main() {
  test('physical page passes consecutive verse keys across three surahs', () {
    final keys = nativePageVerseKeys([
      {'surah': 112, 'ayah': 4}, {'surah': 113, 'ayah': 1},
      {'surah': 113, 'ayah': 2}, {'surah': 113, 'ayah': 3},
      {'surah': 113, 'ayah': 4}, {'surah': 113, 'ayah': 5},
      {'surah': 114, 'ayah': 1},
    ]);
    expect(keys.first, (suraIdx: 112, ayaIdx: 4));
    expect(keys.last, (suraIdx: 114, ayaIdx: 1));
    expect(keys.length, 7);
    expect(() => nativePageVerseKeys([{'surah': 113, 'ayah': 1}, {'surah': 113, 'ayah': 3}]), throwsA(anything));
    expect(() => nativePageVerseKeys([{'surah': 114, 'ayah': 6}, {'surah': 1, 'ayah': 1}]), throwsA(anything));
  });
  test('native coverage tolerates partial errors without revealing full omissions', () {
    const correct = TasmeeErrorKind.correct;
    const normal = TasmeeErrorKind.normal;
    const vowel = TasmeeErrorKind.tashkeel;
    const tajweed = TasmeeErrorKind.tajweed;
    TasmeeWordMistake mistake(TasmeeErrorKind kind, String operation, int count) =>
        TasmeeWordMistake(kind: kind, errorType: operation, wrongUnits: count);
    expect(nativeCompletionHasCoverage(correct, null, 3), isTrue);
    expect(nativeCompletionHasCoverage(correct, null, 0), isFalse);
    expect(nativeCompletionHasCoverage(normal, null, 3), isFalse);
    for (final kind in [normal, vowel, tajweed]) {
      expect(nativeCompletionHasCoverage(kind, mistake(kind, 'insert', 1), 3), isTrue);
      expect(nativeCompletionHasCoverage(kind, mistake(kind, 'delete', 1), 3), isTrue);
      expect(nativeCompletionHasCoverage(kind, mistake(kind, 'replace', 1), 3), isTrue);
      expect(nativeCompletionHasCoverage(kind, mistake(kind, 'delete', 3), 3), isFalse);
      expect(nativeCompletionHasCoverage(kind, mistake(kind, 'insert', 3), 3), isFalse);
      expect(nativeCompletionHasCoverage(kind, mistake(kind, 'insert', 0), 3), isFalse);
      expect(nativeCompletionHasCoverage(kind, mistake(kind, 'unknown', 1), 3), isFalse);
    }
  });
}
