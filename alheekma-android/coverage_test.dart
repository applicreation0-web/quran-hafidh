import 'package:flutter_test/flutter_test.dart';
import 'package:quran_library/src/tasmee/engine/tasmee_error_kind.dart';
import '../lib/main.dart';

void main() {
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
