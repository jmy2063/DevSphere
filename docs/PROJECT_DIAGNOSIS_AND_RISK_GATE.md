# 프로젝트 진단 · 영향 전파 재생 · PR 위험 검사 (2026-12-01)

## 1. 프로젝트 진단

ZIP을 올리면 변경을 고르기 전에 코드 전체를 점검해 보여줍니다. API는 `GET /api/analysis/{projectId}/insights` 입니다.

| 항목 | 규칙 |
|---|---|
| 핵심 메서드 | 도달하는 API 수, 호출하는 메서드 수 순서. getter/setter, toString·equals·hashCode 제외 |
| API 데이터 흐름 | 핸들러에서 호출로 이어지는 Service·Repository와 테이블 |
| 순환 의존 | 클래스 의존의 강연결 요소. Entity끼리만이면 참고로 표시 |
| 계층 점검 | 데이터 계층→상위 계층, Service→Controller 는 수정 권장. Controller→Repository 는 확인 |
| 테스트 연결 | 테스트 코드가 참조하는 클래스 비율 (실행 커버리지 아님) |

결과는 Markdown 진단 보고서로 저장할 수 있습니다. 모든 항목은 정적 그래프에 대한 규칙이며 AI 추측이 없습니다.

## 2. 영향 전파 재생

영향 분석 결과를 탐색 단계별 열로 배치하고 `전파 재생`으로 순서대로 보여줍니다. 선은 분석 결과의 근거 경로에 있는
마지막 연결만 그립니다. 한 열은 9개까지 표시하고 나머지는 `+N개 더`로 알립니다.
운영체제의 '동작 줄이기' 설정을 켜면 움직임 효과를 끕니다.

## 3. PR 위험 검사 (명령줄 · CI)

JDK 17 이상과 git만 있으면 서버 없이 실행합니다.

```bash
./risk-gate.sh <기준 ref> [프로젝트 폴더] [옵션]
./risk-gate.sh origin/main ../my-service --require-tests --out gate.md
```

| 옵션 | 뜻 |
|---|---|
| `--scope LOCAL\|FEATURE\|SYSTEM` | 영향 탐색 범위 (기본 FEATURE) |
| `--require-tests` | 테스트가 참조하지 않는 클래스를 바꾸면 실패 |
| `--max-apis N` | 영향 후보 API가 N개를 넘으면 실패 |
| `--fail-on LEVEL` | CRI 등급이 LEVEL 이상이면 실패 (아래 주의 참고) |
| `--strict` | 분석하지 못한 변경이 있으면 실패 |
| `--out FILE` | Markdown 보고서 저장 |

종료 코드는 `0` 통과, `1` 정책 위반, `2` 실행 불가입니다. 옵션이 없으면 알리기만 합니다.

- 기준 ref와 HEAD의 공통 조상을 현재 작업 폴더와 비교합니다. 커밋하지 않은 변경과 새 파일도 포함합니다.
- 바뀐 줄은 해당 메서드에, 메서드 밖이면 클래스에 연결합니다. 삭제한 줄은 변경 전 코드에서 위치를 찾습니다.
- 주석·공백·import만 바뀌면 점수를 매기지 않습니다. 테스트 파일 변경은 실행 후보로 표시합니다.
- 삭제한 파일·메서드, 이름을 바꾼 파일은 `분석하지 못했거나 근사한 부분`에 따로 적습니다.
- 테스트 후보 명령은 Gradle 단일 모듈 형식입니다. 후보 실행은 전체 테스트를 대신하지 않습니다.
- GitHub Actions 예시는 [`docs/ci/devsphere-risk-gate.yml`](ci/devsphere-risk-gate.yml) 에 있습니다. 실제 Actions에서는 아직 실행해 보지 않았습니다.
- Windows에서는 Git Bash로 실행하도록 만들었지만 Windows에서 실행해 확인하지는 않았습니다.

> **주의: CRI 기준은 신중하게 정하세요.** CRI는 변경 메서드의 소유 클래스를 함께 시작점으로 삼기 때문에
> 작은 프로젝트에서는 대부분 높게 나옵니다(내장 샘플은 메서드 12개 전부 CRITICAL). 병합 차단에는
> `--require-tests`, `--max-apis`, `--strict` 처럼 뜻이 분명한 조건을 먼저 권합니다.

## 검증

- `verify-core.sh` / `.bat`: 진단 23개, 위험 검사 33개 이상 (UTF-8 환경에서 34개; git이 없으면 명령줄 항목은 건너뜀)
- `tools/insight-browser-smoke.cjs`: 진단 화면·재시도·보고서 저장·전파 재생·모바일 (API 응답은 모의값)
- `tools/impact-wave-unit.cjs`: 전파 배치와 진단 보고서 이스케이프
