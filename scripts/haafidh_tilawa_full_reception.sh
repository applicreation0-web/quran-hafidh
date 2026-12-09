#!/usr/bin/env bash
set -euo pipefail
status=0
bash scripts/haafidh_210_adversarial_reception.sh || status=1
bash scripts/haafidh_tilawa_learner_reception.sh || status=1
exit "$status"
