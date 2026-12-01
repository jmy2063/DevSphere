# 실제 변경 사례 독립 검토지

이 검토지는 **사람이 소스 변경을 읽고 예상 영향을 먼저 기록**하기 위한 빈 양식이다. 기존 `benchmarks/real-changes/labels.tsv`, 결과 TSV, 앱의 영향 후보는 **1단계 기록을 마칠 때까지 열지 않는다**. 기존 라벨은 에이전트가 작성했으므로 이 양식을 채우기 전에는 독립 검수가 완료된 것이 아니다.

## 준비

대상은 Spring Petclinic의 **서로 다른 실제 커밋 두 건, 변경 지점 세 곳**이다.

| 사례 | BASE → HEAD | 소스 변경 |
|---|---|---|
| A·B | `0d064b04958da7715a9138459bafbde3bd10949d` → [`500158f732419217507c7656904b8e6aa1bcc0d6`](https://github.com/spring-projects/spring-petclinic/commit/500158f732419217507c7656904b8e6aa1bcc0d6) | 페이지 범위 리다이렉트. 저장소의 [원본 diff](../benchmarks/real-changes/pagination.patch)에도 보관 |
| C | `3c7ab98ae7ebb433fad746ea891fd97f5103671b` → [`f3c74834e31079f69855e9c9eddb34fceb40a8d9`](https://github.com/spring-projects/spring-petclinic/commit/f3c74834e31079f69855e9c9eddb34fceb40a8d9) | Visit 설명 길이 검증 |

A와 B는 **하나의 커밋**에서 바뀐 메서드이므로 독립된 실제 변경 두 건으로 세지 않는다. 소스는 로컬 `.benchmark-cache/spring-petclinic`의 위 커밋들로도 확인할 수 있다.

작성 전 이 파일을 `benchmark-output/human-review-날짜.md`로 복사해 그 사본을 채운다. `benchmark-output`은 Git에서 제외되므로 개인 검토 메모와 공유할 결과를 구분할 수 있다.

검토자: `____________`　검토일: `____________`　소스 버전 확인: `____________`

## 1. 분석 결과를 보기 전 예상 영향 작성

아래 세 사례를 따로 작성한다. 각 행에 **포함 / 제외 / 판단 보류**, 정확한 클래스·메서드·API·테스트 이름, 소스 파일과 근거를 적는다. 추측이라면 판단 보류로 남긴다. 테스트는 실행 결과가 아니라 변경을 검증할 후보로 기록한다.

### 사례 A: `VetController.showVetList`

변경: 잘못된 페이지 번호에서 수의사 HTML 목록으로 리다이렉트하도록 수정.

| 판단 | 예상 대상과 종류 | 소스 파일·줄 또는 근거 구절 | 이유 |
|---|---|---|---|
|  |  |  |  |
|  |  |  |  |
|  |  |  |  |

### 사례 B: `OwnerController.processFindForm`

변경: 잘못된 페이지 번호에서 검색 조건을 보존하고 보호자 목록으로 리다이렉트하도록 수정.

| 판단 | 예상 대상과 종류 | 소스 파일·줄 또는 근거 구절 | 이유 |
|---|---|---|---|
|  |  |  |  |
|  |  |  |  |
|  |  |  |  |

### 사례 C: `Visit.description`

변경: 방문 설명 필드에 최대 255자 검증을 추가. A·B와 다른 실제 커밋이다.

| 판단 | 예상 대상과 종류 | 소스 파일·줄 또는 근거 구절 | 이유 |
|---|---|---|---|
|  |  |  |  |
|  |  |  |  |
|  |  |  |  |

예상 영향 기록 완료 시각: `____________`　이 시각 이후에만 아래 단계를 진행한다.

## 2. 프로그램 결과와 대조

1. 각 커밋의 고정 ZIP을 업로드한다. 현재 작업 폴더에는 `benchmark-output/petclinic-pagination-500158f.zip`과 `benchmark-output/petclinic-visit-size-f3c7483.zip`을 준비했다. 아래 명령으로 다시 만들 수 있다. ZIP 버전과 분석 대상을 먼저 확인한다.
2. A·B는 첫 ZIP의 변경 메서드를 각각 **LOCAL** 범위로, C는 두 번째 ZIP의 `Visit` 엔티티와 Commit 보고서를 검토한다. 첫 단계의 예상 목록은 수정하지 않는다.
3. 예측 후보마다 `맞음 / 잘못 포함 / 판단 보류`를 기록하고, 예상했지만 없는 대상은 `누락`으로 남긴다. 대표 경로의 관계·방향·소스 위치를 직접 확인한다.
4. 앱의 `저장된 JSON 검토·비교` → `검토 기록 편집`에서 판단과 이유를 저장한다. 완료 후 **검토 기록 포함 JSON 저장**을 눌러 별도 파일로 보관한다. [검토 기록 사용법](REVIEW_NOTES_2026_10_17.md)을 참고한다.

| 사례 | 맞음 | 잘못 포함 | 누락 | 판단 보류 | 잘못된 경로·매핑 메모 |
|---|---:|---:|---:|---:|---|
| A |  |  |  |  |  |
| B |  |  |  |  |  |
| C |  |  |  |  |  |

저장한 JSON 파일명·SHA-256: `____________`　검토 완료 시각: `____________`

## 3. 결론과 다음 사례

- 시연을 막는 문제 및 재현 절차: `____________`
- 검토한 범위 밖의 미판정 후보 수와 이유: `____________`
- 추가로 검토할 **다른 실제 커밋**과 고정 BASE/HEAD: `____________`

### ZIP 다시 만들기 (PowerShell)

`.benchmark-cache/spring-petclinic`에 두 커밋이 있을 때 프로젝트 루트에서 실행한다. ZIP은 Git에서 제외되는 `benchmark-output`에 만든다.

```powershell
$outputRoot = Join-Path (Get-Location) 'benchmark-output'
New-Item -ItemType Directory -Path $outputRoot -Force | Out-Null
git -C .benchmark-cache/spring-petclinic archive --format=zip "--output=$(Join-Path $outputRoot 'petclinic-pagination-500158f.zip')" 500158f732419217507c7656904b8e6aa1bcc0d6
git -C .benchmark-cache/spring-petclinic archive --format=zip "--output=$(Join-Path $outputRoot 'petclinic-visit-size-f3c7483.zip')" f3c74834e31079f69855e9c9eddb34fceb40a8d9
Get-FileHash (Join-Path $outputRoot 'petclinic-*.zip') -Algorithm SHA256
```

이번 준비 파일의 SHA-256은 A·B ZIP `3e1499628f4416a5f0993a433a5c116d10282584e7ca24038d049faa2518d5e0`, C ZIP `3827482be23d43adf63ecb1e1cf6ee59d7adcbb825489ba6108ca82680ae8453`이다. 파일을 다시 만들었거나 캐시를 새로 준비했다면 직접 계산한 해시를 검토 기록에 남긴다.

사람이 기록을 완료하고 미판정 후보를 검토하기 전에는 [MVP 완료 체크리스트](MVP_FINISH_CHECKLIST.md)의 실제 사례 항목을 완료로 바꾸지 않는다. `맞음` 비율이나 기존 30개 공개 소스 검사를 전체 영향 정확도라고 표현하지 않는다. CRI는 장애 확률이 아니다.
