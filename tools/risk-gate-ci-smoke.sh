#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
scratch="$(mktemp -d)"
trap 'rm -rf "$scratch"' EXIT
project="$scratch/project"
source="$project/src/main/java/demo"
mkdir -p "$source"
git -C "$project" init --quiet
cat > "$source/OrderController.java" <<'JAVA'
package demo;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OrderController {
    @GetMapping("/orders")
    public int count() {
        return 1;
    }
}
JAVA
git -C "$project" add .
git -C "$project" -c user.name=CI -c user.email=ci@example.invalid commit --quiet -m Base
base="$(git -C "$project" rev-parse HEAD)"
sed -i 's/return 1;/return 2;/' "$source/OrderController.java"
git -C "$project" -c user.name=CI -c user.email=ci@example.invalid commit --quiet -am Change

bash "$ROOT/risk-gate.sh" "$base" "$project" --out "$scratch/pass.md"
grep -Fq 'GET /orders' "$scratch/pass.md"
grep -Fq '통과' "$scratch/pass.md"

status=0
bash "$ROOT/risk-gate.sh" "$base" "$project" --max-apis 0 --out "$scratch/fail.md" || status=$?
test "$status" -eq 1
grep -Fq '기준 위반' "$scratch/fail.md"
