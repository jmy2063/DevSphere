# 실제 변경 KPI 평가

## 준비와 독립 검수

[검토지](INDEPENDENT_REVIEW_WORKSHEET.md)와 [입력 양식](../benchmarks/real-changes/independent-review.template.json)을 복사한다. 실제 커밋 두 건, 변경 지점 세 곳을 사용한다. DevSphere 커밋 SHA도 기록한다. A·B는 같은 커밋의 서로 다른 지점이다.

1. 기존 라벨과 제품 결과를 보지 않은 검수자가 실제 diff 및 소스를 읽는다. 변경점별 평가 범위에 들어가는 코드 요소·관계와 영향받는 테스트를 정확한 ID로 적고, 근거 파일과 줄을 보관한다.
2. 제품을 실행하기 전에 정답과 평가 범위, Top-3 기준을 고정한다. 평가 범위는 변경점과 관련한 코드 요소 및 호출·참조·API·DB·테스트 관계를 포함한다. 독립 검수 기록의 링크 또는 파일명을 `evidence`에 적는다.
3. 제품 결과를 열고 같은 평가 범위 및 ID 표현으로 추출 결과 전체와 테스트 순위를 기록한다. 같은 ID 목록 안에 중복을 두지 않는다. 누락된 실제 요소를 정답에서 지우거나, 예상하지 못한 예측을 목록에서 제거하지 않는다. 판단 보류가 남아 있으면 `adjudication_complete`를 false로 둔다.
4. 수작업과 도구 사용의 결과물은 각각 영향 코드·API·DB·테스트 목록 및 근거로 통일한다. 같은 변경을 기억하는 효과를 줄이도록 검토자를 나누고 사례별 담당 순서를 교차한다. 작업 시작부터 제출까지 ZIP 준비·업로드·검토·수정을 포함해 초 단위로 기록한다. 동일한 완료·품질 기준을 충족한 두 기록에만 `comparable_timing`을 true로 둔다. 사용한 환경과 검토자 배정은 근거 기록에 남긴다.

## 입력과 계산

- `expected_structure`, `predicted_structure`는 요소 및 관계의 전체 ID 목록이다. 예를 들어 `api:GET:/vets.html`, `edge:controller-id|EXPOSES|api-id`처럼 종류가 드러나는 동일한 표현을 양쪽에서 사용한다.
- `expected_tests`는 사람이 검증한 테스트 클래스 ID 목록이고, `ranked_tests`는 도구가 제시한 순서를 유지한 테스트 ID 목록이다.
- Precision = TP / (TP + FP), Recall = TP / (TP + FN). 세 사례의 TP·FP·FN을 합산한다.
- Hit@3 = 상위 3개 추천에 기대 테스트가 1개 이상 있는 사례 수 / 평가 사례 수.
- 시간 단축률 = 1 − 도구 사용 시간 합계 / 수작업 시간 합계.
- 목표는 각각 90%, 90%, 80%, 50%다. 세 사례에서 Hit@3 80%를 넘으려면 세 사례 모두 적중해야 한다. 결과는 이 표본에만 적용한다.

```bash
python3 tools/score-independent-review.py benchmark-output/independent-review.json
```

입력이 비어 있거나 검수·비교 가능한 시간이 빠져 있으면 종합 판정은 `pending`이다. 설계상 최소 두 개의 서로 다른 커밋이 필요하다. 사람이 확정한 입력과 원본 근거 기록을 계산 결과와 함께 보관한다. 기존 에이전트 라벨 및 합성 점수는 독립 평가 입력으로 사용하지 않는다.
