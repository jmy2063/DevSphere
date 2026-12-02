# DevSphere AX 5.0

**Software Knowledge Graph + AI Agent 기반 엔터프라이즈 SW 변경 리스크 분석 플랫폼**

DevSphere AX는 Java/Spring Boot 프로젝트와 GitHub Commit/PR 변경정보를 분석하여 **변경 Method → Software Knowledge Graph → LOCAL/FEATURE/SYSTEM 영향 범위 → Change Risk Index(CRI) → Evidence Path → AI 설명**으로 연결하는 변경 리스크 분석 플랫폼입니다.

> 핵심 원칙: **Graph가 영향 사실과 경로를 찾고, AI는 그 근거를 설명합니다.**

## 개발 중 개선 사항 (2026-10-06)

전체 영향 후보 검색/유형 필터, 테스트 근거 위치, Node ID 복사, 근거 경로별 그래프 탐색을 추가했습니다.
3개 합성 fixture의 30개 시나리오 평가는 `verify-benchmark.ps1` 또는 `bash verify-benchmark.sh`로 반복 실행합니다.
합성 평가 수치는 실제 서비스의 정확도를 의미하지 않습니다.
변경 내용과 검증 범위는 `docs/IMPROVEMENT_REPORT_2026_10_06.md`, 데이터 설명은 `benchmarks/README.md`를 참고합니다.

후속 개선에서는 공식 Spring 예제 3개를 고정한 30개 소스 검증 항목을 추가하고,
Spring Data 저장소·상속 메소드·패키지 타입 해석과 Windows UTF-8 분석을 보완했습니다.
실제 HTTP/브라우저/GitHub 커밋 검증과 빌드 결과는 `docs/IMPROVEMENT_REPORT_2026_10_07.md`를 참고합니다.

PR 주소를 붙여 넣으면 base/head, 파일별 매핑 사유, 중복 제거 영향과 테스트 후보를 함께 표시합니다.
ZIP 커밋 SHA가 base/head와 다르면 분석을 중단하며, SHA는 사용자 선언으로 표시합니다.
실제 Petclinic PR 검증과 사용법은 `docs/PR_WORKFLOW_REPORT_2026_10_07.md`를 참고합니다.

2026-10-15 개선에서는 SHA 없이 Java 내용을 비교해 HEAD/BASE 분석 방향을 자동으로 선택합니다.
내용 불일치에는 원본 ZIP 다운로드 경로를 제공하고, 고정 Chromium 브라우저 회귀 검사를 CI에 연결했습니다.
최신 사용법과 로컬 검증 기록은 `docs/SOURCE_VERIFICATION_REPORT_2026_10_15.md`를 참고합니다.

실제 Spring 소스의 변경 가정 3개·포함/제외 계약 21개를 추가하고,
공유 테스트를 경유해 다른 업무로 퍼지는 영향 오탐을 수정했습니다.
수정 전후 결과와 평가 범위는 `docs/IMPACT_REVIEW_REPORT_2026_10_15.md`를 참고합니다.

분석 결과의 **HTML 보고서** 버튼으로 서버 없이 읽을 수 있는 검토 문서를 저장할 수 있습니다.
개별 영향·범위 비교·PR/Commit·기대 대상 평가, 소스 검증 상태와 근거 경로를 포함합니다.
사용법과 검증 결과는 `docs/HTML_REVIEW_REPORT_2026_10_15.md`에 있습니다.

실제 Petclinic 페이지 범위 수정 커밋에서도 변경 메서드 2개·명시적 대상 7개를 검토했습니다.
같은 컨트롤러의 별도 API로 퍼지던 오탐 3개를 수정했으며, 원본 patch 검증과 회귀 검사를 CI에 추가했습니다.
방문 설명 길이 검증 커밋을 추가해 지금은 실제 커밋 2건, 사례 3개, 명시적 라벨 10개를 자동 검증합니다.
범위와 남은 미판정 후보는 [실제 커밋 검토 기록](benchmarks/real-changes/README.md)에 있습니다. 독립적인 사람 검수는 아직 남아 있습니다.

## 요구사항 영향 탐색 (2026-12-01)

커밋이 없는 새 요구사항을 입력하면 관련 코드·API·데이터 후보, 작업 순서(데이터 → 저장소 → 로직 → API → 검증),
회귀 테스트 우선순위와 테스트 공백을 보여주고 Markdown 변경안으로 저장합니다.
단어와 코드 이름의 일치, 정적 그래프 관계만 사용하며 AI 추측은 포함하지 않습니다.
사용법과 한계는 [요구사항 영향 탐색](docs/REQUIREMENT_EXPLORER.md)을 참고합니다.

## 프로젝트 진단 · 영향 전파 재생 · PR 위험 검사 (2026-12-01)

- **프로젝트 진단**: 업로드 직후 핵심 메서드, API→테이블 흐름, 순환 의존·계층 위반 후보, 테스트 연결 공백을 보여주고 Markdown으로 저장합니다.
- **영향 전파 재생**: 변경이 단계별로 어디까지 닿는지 근거 경로로 재생합니다.
- **PR 위험 검사**: `./risk-gate.sh origin/main <프로젝트>` 로 병합 전에 영향 API·테이블·실행할 테스트를 확인하고, 정한 기준을 어기면 실패시킵니다.

규칙과 한계는 [진단·전파 재생·위험 검사](docs/PROJECT_DIAGNOSIS_AND_RISK_GATE.md)를 참고합니다.

## 자동 검증 항목

- Core regression **64 assertions PASS**
- Backend 전체 Java source syntax parse PASS
- Backend 전체 main source **dependency API stub 기반 semantic compile PASS**
- Frontend TS/TSX syntax parse PASS
- Frontend **strict semantic typecheck PASS**
- Java 17 `--release 17` 호환 검증
- `this.method()` receiver 해석 보강
- local variable receiver method call 해석 보강
- Generic type 내부 domain dependency 보존 (`List<OrderEntity>` 등)
- overload Method를 parameter signature로 구분 표시
- GitHub Unified Diff OLD/NEW line 분리
- PR rename/base/head Method 매핑 보강
- GitHub API response bounded-read / timeout / pagination
- AI response bounded-read + 최소 Subgraph 전송 + deterministic fallback
- Graph data defensive copy / confidence validation
- Neo4j project identity 격리 + 삭제/eviction 시 best-effort cleanup
- ZIP Slip / duplicate path / expanded-size / single-file-size / path-depth 제한
- Backend 기본 bind 주소 `127.0.0.1`
- Method 노드를 포함하는 균형형 Knowledge Graph UI
- 발표 PC용 JDK-only standalone HTML fallback demo
- `verify-final-strict.ps1` 최종 Hard Quality Gate 추가

## 핵심 기능

- Java 17 / Spring Boot AST static analysis
- Controller / Service / Repository / Entity / Method / API / Test / Table 추출
- Method start/end line 및 readable signature
- Software Knowledge Graph
- Method Call / Dependency / API / Entity / Table / Test 관계
- LOCAL(2-hop) / FEATURE(4-hop) / SYSTEM(6-hop)
- Confidence-weighted traversal + cycle guard + hard node cap + pruning
- UPSTREAM / DOWNSTREAM
- source path + line range Impact Path
- CRI 0–100 + LOW(0–24) / MEDIUM(25–49) / HIGH(50–74) / CRITICAL(75–100) — 제안서의 3단계에 최상위 구간 CRITICAL을 추가
- CRI Breakdown: Blast Radius / Critical Surface / Propagation / Coupling / Test Gap
- Evidence Confidence
- LOCAL / FEATURE / SYSTEM 3단계 비교
- GitHub PR/Commit Diff → 변경 Method 자동 매핑
- Ground Truth Precision / Recall / F1 / Top-k 평가
- Grounded AI explanation + deterministic fallback
- Optional Neo4j persistence
- React + TypeScript Dashboard
- JSON report export


## Windows 설치형 실행 파일

최종 배포본에는 `DevSphere_AX_Setup.exe`가 함께 제공됩니다. 설치 후 `DevSphere_AX.exe` 런처에서 Standalone Demo, Full Web 실행, Core Verification, Strict Quality Gate를 선택할 수 있습니다. 상세 내용은 `docs/WINDOWS_INSTALLER.md`를 참고합니다.

## 가장 먼저 실행

Windows:

```bat
verify-core.bat
```

macOS/Linux:

```bash
./verify-core.sh
```

정상 기준:

```text
ALL CORE TESTS PASSED: 64
```

JDK-only 발표 안전 데모:

```bat
report-demo.bat
```

출력: `demo-output/DevSphere_AX_Report.html`

## 정식 Web 실행

### Backend
JDK 17+에서 IntelliJ IDEA로 `backend`를 Gradle Project로 열고:

```text
Gradle Sync → test → bootRun
```

별도 Gradle 설치 없이 포함된 Wrapper로 빌드할 수 있습니다. JDK 17을 설치하고 JAVA_HOME에 지정하세요.
처음 실행할 때 Gradle 배포본과 Maven 의존성을 다운로드합니다.

```powershell
cd backend
.\gradlew.bat clean test bootJar --no-daemon
.\gradlew.bat bootRun --no-daemon
```

Windows 실행 스크립트:

```bat
run-backend.bat
```

기본 Backend: `http://127.0.0.1:8080`

### Frontend
Node.js 20–24와 npm 10+:

```bash
cd frontend
npm ci
npm run typecheck
npm run build
npm run dev
```

필요 시 `.env`:

```env
VITE_API_URL=http://127.0.0.1:8080
```

## 최종 발표 PC Hard Quality Gate

의존성까지 설치한 최종 PC에서는 다음을 실행합니다.

```powershell
powershell -ExecutionPolicy Bypass -File .\verify-final-strict.ps1
```

성공 기준:

```text
=== STRICT QUALITY GATE PASSED ===
```

이 Strict Gate는 Core regression, semantic checks, standalone smoke demo, Backend `clean test bootJar`, Frontend `typecheck + build`, 최종 산출물 존재를 모두 확인합니다.

## 시연 권장 흐름

1. `샘플로 체험` 클릭 (내장 `sample-spring-project.zip` 업로드, `OrderService.createOrder()` 자동 선택)
2. 직접 준비한 코드는 `ZIP 선택`으로 업로드 후 변경 메서드 선택
3. 업로드 직후 `프로젝트 진단`에서 우선 확인할 일과 핵심 메서드를 보고 `이 메서드 분석` → `전파 재생`
   이어서 `3단계 비교` → LOCAL / FEATURE / SYSTEM 차이 확인
4. SYSTEM 분석 → Payment / Inventory / Audit / Repository / Entity / Table / API / Test 광역 경로 확인
5. Impact Path에서 실제 파일/라인 확인
6. CRI Breakdown + Evidence Confidence 설명
7. GitHub PR/Commit 연결 시 changed line → changed Method 자동 분석
8. Ground Truth 평가 또는 JSON/HTML 보고서 저장
9. `저장된 JSON 검토·비교`에서 기준·비교 파일을 불러와 영향·테스트 후보 증감 확인
10. `비교 HTML 보고서 저장`으로 선택한 범위의 증감과 이전·이후 근거 전체를 저장해 오프라인 검토·공유
11. 저장한 결과의 `검토 기록 편집`에서 판단·이유·그래프 내 누락 후보를 남기고 `검토 기록 포함 JSON 저장`으로 보관
12. 검토 편집의 `선택 대상의 분석 근거`에서 소스 위치·변경 시작점별 경로를 확인하고 `다음 미기록 후보`로 순서대로 검토
13. `이 브라우저에 검토 자동 보관`을 켜면 기준·비교 결과와 저장한 판단을 다음 접속 때 복구 ([사용법·제한](docs/REVIEW_WORKSPACE_2026_10_17.md))

저장한 JSON은 서버 분석 세션을 복원하지 않고 읽기 전용으로 검토합니다. 다른 업로드의 일반 분석은 동일한 프로젝트 비교 키와 변경 시작점·범위·깊이가 필요합니다. 사용법과 검증 결과: [저장 결과 검토·비교](docs/SAVED_REVIEW_REPORT_2026_10_16.md).

## CRI의 정확한 의미

CRI는 **장애 발생 확률이 아닙니다.**
Software Knowledge Graph에서 관찰된 변경 범위, 중요 영향 표면, 전파 깊이, 결합도, 테스트 공백을 조합한 **상대 변경 위험지수**입니다. 영향 폭과 API·데이터 계층 점수에는 개별 경로의 신뢰도를 반영합니다. [산정 방식과 PR 위험 검사](docs/PROJECT_DIAGNOSIS_AND_RISK_GATE.md)

## 품질 표현

DevSphere AX 5.0의 품질 주장은 **자동 검증이 실제로 확인한 범위**로 한정합니다. 확인하지 않은 환경과 입력은 [알려진 분석 경계](docs/KNOWN_LIMITATIONS.md)에 적습니다.

모든 OS·네트워크·외부 API·미래 입력까지 포함한 수학적 의미의 “오류 0%”는 어떤 일반 소프트웨어도 정직하게 보장할 수 없습니다. 최종 발표 PC에서 `verify-final-strict.ps1`까지 통과한 상태를 최종 릴리스 승인 기준으로 사용합니다.

자세한 문서:
- `docs/QUALITY_GATE.md`
- `docs/KNOWN_LIMITATIONS.md`
- `docs/WIDE_SCOPE_RISK_DESIGN.md`
- `docs/FINAL_DEMO_CHECKLIST.md`
