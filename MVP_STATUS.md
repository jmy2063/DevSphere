# DevSphere AX 5.0 — Implementation Status

## 구현 완료
- [x] Java/Spring AST static analysis
- [x] Controller / Service / Repository / Entity / Method / API / Test / Table
- [x] Method start/end line + readable overload signature
- [x] Generic domain dependency extraction
- [x] Field / parameter / local-variable receiver call resolution
- [x] `this.method()` call resolution
- [x] Software Knowledge Graph
- [x] LOCAL / FEATURE / SYSTEM impact analysis
- [x] SYSTEM 6-hop wide-scope traversal
- [x] Confidence decay / pruning / cycle guard / hard node cap
- [x] UPSTREAM / DOWNSTREAM
- [x] CRI 0–100 + explainable breakdown
- [x] Evidence Confidence
- [x] source path + line range Impact Path
- [x] GitHub PR/Commit OLD/NEW Diff → changed Method mapping
- [x] Ground Truth evaluation
- [x] AI grounded explanation + deterministic fallback
- [x] Optional project-isolated Neo4j synchronization
- [x] React dashboard incl. Method graph visualization
- [x] JSON report export
- [x] Secure ZIP extraction
- [x] JDK-only standalone HTML fallback
- [x] 62 core regression assertions
- [x] backend semantic compile gate
- [x] frontend semantic typecheck gate
- [x] strict final-release verification script
- [x] 요구사항 영향 탐색: 관련 코드·API·데이터 후보, 작업 순서, 테스트 우선순위 (38 assertions)
- [x] 첫 실행 안내: 샘플 프로젝트 원클릭 체험, 서버 연결 안내, 용어 도움말

## 제안서 목표 중 미완료 (측정 필요)
- [ ] 사람이 독립적으로 작성한 Ground Truth 기준 Precision / Recall 측정
- [ ] 테스트 추천 Top-k 적중률 측정
- [ ] 수작업 대비 분석 시간 단축 측정

## 의도적 후속 확장
- [ ] Multi-language analyzers
- [ ] Runtime tracing / distributed tracing fusion
- [ ] Incremental cache for very large monorepos
- [ ] Full CI/CD bot integration
- [ ] Enterprise auth/RBAC/organization tenancy

위 항목은 현재 3인·1학기 MVP 범위 밖의 확장 기능이며, 현재 핵심 동작의 결함으로 분류하지 않습니다.
