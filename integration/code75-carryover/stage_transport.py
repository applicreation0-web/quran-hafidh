#!/usr/bin/env python3
"""Stage exact upstream plus an ordered transport barrier; no grading changes."""
import json
import os
from pathlib import Path
import subprocess

root = Path(__file__).resolve().parent
vendor = root / ".upstream-quran-tarteel"
sha = "f69cbb47544cb5b7527a42dbbfcaf97a1a8022d2"
if not vendor.exists():
    subprocess.run(["git","init","-q",str(vendor)],check=True)
    subprocess.run(["git","-C",str(vendor),"remote","add","origin",
                    "https://github.com/Iam-Muslim/Quran-tarteel.git"],check=True)
subprocess.run(["git","-C",str(vendor),"fetch","--depth=1","origin",sha],check=True)
subprocess.run(["git","-C",str(vendor),"checkout","--detach","--force",sha],check=True)
assert subprocess.check_output(["git","-C",str(vendor),"rev-parse","HEAD"],text=True).strip()==sha

def replace(path, before, after):
    file=vendor/path
    src=file.read_text()
    if src.count(before)!=1:
        raise RuntimeError(f"Unexpected upstream source: {path}: {before[:80]}")
    file.write_text(src.replace(before,after,1))

worker="lib/src/dictation/worker.dart"
replace(worker,"class StopIsolateCommand extends IsolateCommand {",
"""class CarryoverDrainCommand extends IsolateCommand {
  final int id;
  const CarryoverDrainCommand(this.id);
}

class StopIsolateCommand extends IsolateCommand {""")
replace(worker,"class WordMatchedEvent extends IsolateEvent {",
"""class CarryoverDrainedEvent extends IsolateEvent {
  final int id;
  final int surah;
  final int cursor;
  final bool isFinal;
  final double? suffixStartSeconds;
  const CarryoverDrainedEvent(
    this.id, this.surah, this.cursor, this.isFinal, this.suffixStartSeconds);
}

class WordMatchedEvent extends IsolateEvent {""")
replace(worker,"  Future<void> start() => _transport.start();",
"""  // Single ordered observation channel, including errors and drain markers.
  final _carryoverEvents = StreamController<IsolateEvent>.broadcast();
  Stream<IsolateEvent> get carryoverEvents => _carryoverEvents.stream;
  void requestCarryoverDrain(int id) => send(CarryoverDrainCommand(id));

  Future<void> start() => _transport.start();""")
replace(worker,"    switch (event) {\n      case WordMatchedEvent():",
"""    if (!_carryoverEvents.isClosed) _carryoverEvents.add(event);
    switch (event) {
      case CarryoverDrainedEvent():
        break;
      case WordMatchedEvent():""")
replace(worker,"    _transport.stop();\n    _wordStreamController.close();",
"""    _transport.stop();
    _carryoverEvents.close();
    _wordStreamController.close();""")
replace("lib/src/dictation/sequencer.dart",
"""      case StopIsolateCommand():
        return false;""",
"""      case CarryoverDrainCommand(:final id):
        final cut = asrCharAnchor;
        // An entire source token can be replayed, never part of a token.
        final suffixStart = cut >= 0 && cut < currentSegmentTimestamps.length &&
                (cut == 0 || currentSegmentTimestamps[cut - 1] <
                    currentSegmentTimestamps[cut])
            ? currentSegmentTimestamps[cut] : null;
        onEvent(CarryoverDrainedEvent(
          id, currentSurahNumber, targetWordCursor, _isFinal, suffixStart));
      case StopIsolateCommand():
        return false;""")
replace("lib/scoring.dart",
"""    show WordEvaluationVerdict, WordMatchedEvent, AutoReanchorEvent;""",
"""    show WordEvaluationVerdict, WordMatchedEvent, AutoReanchorEvent,
      IsolateEvent, IsolateErrorEvent, CarryoverDrainedEvent;""")
replace("lib/scoring.dart","  TrackerConfig get config => _config;",
"""  // Transport-only API: observe worker output and acknowledge a command
  // queued after all final transcript submissions. No change to scoring.
  Stream<IsolateEvent> get carryoverEvents => _isolate.carryoverEvents;
  void requestCarryoverDrain(int id) {
    _requireActive();
    if (!_isInitialized) throw StateError('Scorer not initialized');
    _isolate.requestCarryoverDrain(id);
  }

  TrackerConfig get config => _config;""")
# Maintain the official SDK decoder and lifecycle. Let the host slice the
# already decoded transcript at a committed source boundary before scoring.
binder="lib/quran_tarteel.dart"
replace(binder, "  final QuranScorer scorer;", """  final QuranScorer scorer;
  final void Function(TranscriptionResult)? routeTranscript;""")
replace(binder, "    required this.scorer,", """    required this.scorer,
    this.routeTranscript,""")
replace(binder, "          scorer.feedTranscript(result);",
        "          (routeTranscript ?? scorer.feedTranscript)(result);")
replace(binder, "\n      scorer.feedTranscript(result);",
        "\n      (routeTranscript ?? scorer.feedTranscript)(result);")
# Add an opt-in reference window for the host's terminal replay. The native
# matcher, skip look-ahead, thresholds and ordinary full-Surah input stay intact.
replace("lib/scoring.dart",
"""  void setTargetSurah(
    int surahNumber, {
    int startGlobalWord = 0,
  })""",
"""  void setTargetSurah(
    int surahNumber, {
    int startGlobalWord = 0,
    int? carryoverEndExclusive,
  })""")
replace("lib/scoring.dart",
"""    final words = repository.getSurahWords(surahNumber);
    RangeError.checkValueInInterval(
      startGlobalWord,""",
"""    final reference = repository.getSurahWords(surahNumber);
    if (carryoverEndExclusive != null) {
      RangeError.checkValueInInterval(
        carryoverEndExclusive, 1, reference.length, 'carryoverEndExclusive');
    }
    final words = carryoverEndExclusive == null
        ? reference : reference.sublist(0, carryoverEndExclusive);
    RangeError.checkValueInInterval(
      startGlobalWord,""")
# Only an explicitly marked CI diagnostic build receives the numeric trace.
# No transcripts, audio, key, or user content are emitted. Normal builds retain
# the identical transport patch and default scorer behavior.
event_path = os.environ.get("GITHUB_EVENT_PATH")
if (os.environ.get("GITHUB_REF_NAME") == "fix/haafidh-code76-integration-reception"
        and event_path and Path(event_path).is_file()
        and "[terminal-trace]" in (
            json.loads(Path(event_path).read_text()).get("head_commit") or {}
        ).get("message", "")):
    replace(binder, "          if (result.isFinal) _sawFinalChunk = true;", """
          if (result.isFinal) {
            _sawFinalChunk = true;
            final last = result.timestamps.isEmpty ? 0
                : (result.timestamps.last * 1000).round();
            print('HaafidhTerminalTrace stage=chunk tokens=${result.tokens.length} last_ms=$last');
          }""")
    replace(binder, "    if (!_sawFinalChunk) {", """
    final finished = heads.decoded();
    final lastMs = finished.tokens.isEmpty ? 0 : finished.tokens.last.lastMs;
    print('HaafidhTerminalTrace stage=heads chunk=${_sawFinalChunk ? 1 : 0} final=${finished.isFinal ? 1 : 0} tokens=${finished.tokens.length} last_ms=$lastMs');
    if (!_sawFinalChunk) {""")
    replace("lib/scoring.dart", "    if (normalized.isEmpty) return;", """
    if (result.isFinal) {
      final last = result.timestamps.isEmpty ? 0
          : (result.timestamps.last * 1000).round();
      print('HaafidhTerminalTrace stage=submit tokens=${result.tokens.length} last_ms=$last normalized=${normalized.text.length} trim=$_confirmedTrimCharOffset');
    }
    if (normalized.isEmpty) return;""")
    replace("lib/src/dictation/sequencer.dart",
"""    currentSegmentTokenEnds = cmd.tokenEnds ?? [];
    _processSequence();""",
"""    currentSegmentTokenEnds = cmd.tokenEnds ?? [];
    final cursorBefore = targetWordCursor;
    final remaining = max(0, currentSegmentAsrText.length - asrCharAnchor);
    _processSequence();
    if (cmd.isFinal) {
      final nextMs = asrCharAnchor < currentSegmentTimestamps.length
          ? (currentSegmentTimestamps[asrCharAnchor] * 1000).round() : 0;
      print('HaafidhTerminalTrace stage=worker remaining=$remaining before=$cursorBefore after=$targetWordCursor surah=$currentSurahNumber next_ms=$nextMs');
    }""")
changed=subprocess.check_output(["git","-C",str(vendor),"diff","--name-only"],text=True).splitlines()
assert set(changed)=={worker,binder,"lib/src/dictation/sequencer.dart","lib/scoring.dart"}
subprocess.run(["git","-C",str(vendor),"diff","--check"],check=True)
(root/"pubspec_overrides.yaml").write_text(
    "dependency_overrides:\n  quran_tarteel:\n    path: .upstream-quran-tarteel\n")
print("Pinned upstream; transport-only diff:", changed)
