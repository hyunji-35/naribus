# notebooks

Google Colab(Python)으로 진행한 데이터 분석 노트북입니다.

| 파일 | 내용 |
|---|---|
| `shuttle_eta_analysis.ipynb` | GPS 정제 → 경로 판정 → 정차·주행 구간 분할 → 구간별 소요 시간 → ETA 후보 비교·채택 → 앱용 값 내보내기 (12개 장) |

- 저장된 실행 결과(표·그림)는 그대로 남아 있어 데이터 없이도 과정과 결과를 읽을 수 있습니다. 그림은 집계 결과 위주입니다.
- 다시 실행하려면 원본 GPS 로그가 필요합니다. 로그는 공개하지 않았으므로 노트북 맨 앞의 경로 설정(`BASE`)을 본인 데이터 위치로 바꿔야 합니다.

| 분석 단계 | 문서 |
|---|---|
| GPS 정제, 경로 판정, 진행거리 계산 | [data-pipeline.md](../docs/data-pipeline.md) |
| 정차·주행 구간 분할, 구간별 소요 시간 산출 | [data-pipeline.md](../docs/data-pipeline.md) |
| ETA 후보 비교와 채택 규칙(부트스트랩, 확인 주, LODO), 민감도, 곧 도착 규칙 | [eta-validation.md](../docs/eta-validation.md) |

사용한 테이블과 컬럼은 [data/README.md](../data/README.md)에 설명했습니다.
