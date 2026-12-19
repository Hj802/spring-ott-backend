# 작품 상세·회차 목록·재생 정보 검증 기록

2026-10-30. [API 설계](../design/api.md) 5절의 일반 사용자 조회 중 작품 상세, 시즌별 회차 목록, 재생 정보를 구현하고 실제 MySQL 통합 테스트로 확인한 기록이다. 성능 측정은 하지 않았다. 이후 [006](006-watch-progress.md)에서 이어보기 저장·최근 목록을, [007](007-admin-works-genres.md)에서 관리자 작품·장르 관리를 검증했다. 실제 미디어 전송은 미구현이다.

## 구현한 API

| API | 동작 |
|---|---|
| `GET /api/works/{workId}` | 공개 작품만. 영화: `seasons=[]`, 공개 본편 `movieVideo`. 드라마: `movieVideo=null`, 공개 회차가 있는 시즌만 번호순 |
| `GET /api/seasons/{seasonId}/videos` | 공개 작품의 공개 회차만 회차 번호순, page·size, size+1로 hasNext. 공개 작품에서 공개 회차가 없는 시즌은 200 빈 목록 |
| `GET /api/videos/{videoId}/playback` | 작품·영상 모두 공개일 때 `{videoId, durationSeconds, playbackUrl, resume}`. 기록이 없으면 `resume={0, null}` |

- 없는 자원과 비공개(초안·보관) 자원은 모두 404 `NOT_FOUND`로 같게 응답한다.
- 경로 ID는 1 이상의 십진 정수이고 BIGINT 범위 안이어야 한다. `0`, `-1`, `abc`, `1.0`, `9223372036854775808`은 400이다. 조회 인자가 없는 API에 인자를 보내도 400이다.
- 재생 정보 조회는 이어보기 기록을 만들거나 바꾸지 않는다. 다른 회원의 기록은 조회 조건에 들어가지 않는다.
- `playbackUrl`은 `/media/videos/{videoId}`다. 주소만으로는 권한이 생기지 않도록, 실제 미디어 요청마다 로그인·공개 여부를 다시 확인하는 Nginx 연동은 후속 작업이다.

## 조회 구조와 SQL

시즌·영상·이어보기 엔티티는 다른 테이블을 JPA 연관관계 없이 ID 열로만 참조한다. 연관관계를 쓰면 지연 로딩으로 항목마다 추가 쿼리가 나갈 수 있으므로(N+1), 필요한 데이터를 Querydsl 프로젝션으로 정해진 횟수만 조회한다. Hibernate 통계로 확인한 요청당 SQL 수:

| API | SQL | 내용 |
|---|---:|---|
| 작품 상세 | 3 | 작품, 장르(조인), 영화 본편 또는 공개 회차가 있는 시즌(EXISTS) |
| 회차 목록 | 2 | 시즌의 공개 작품 여부, 회차 페이지 |
| 재생 정보 | 2 | 공개 영상·작품(조인), 본인 이어보기(기본키) |

실제 생성 SQL(테스트 로그):

```sql
select w1_0.id, w1_0.title, w1_0.kind, w1_0.synopsis, w1_0.poster_key, w1_0.release_date
  from works w1_0 where w1_0.id=? and w1_0.status=?
select g1_0.id, g1_0.name from work_genres wg1_0 join genres g1_0 on g1_0.id=wg1_0.genre_id
  where wg1_0.work_id=? order by g1_0.name, g1_0.id
select s1_0.id, s1_0.season_number, s1_0.title from seasons s1_0
  where s1_0.work_id=? and exists(select 1 from videos v1_0
    where v1_0.season_id=s1_0.id and v1_0.status=?) order by s1_0.season_number
select v1_0.id, v1_0.duration_seconds from videos v1_0 join works w1_0 on w1_0.id=v1_0.work_id
  where v1_0.id=? and v1_0.status=? and w1_0.status=?
select wp1_0.position_seconds, wp1_0.version from watch_progress wp1_0
  where wp1_0.user_id=? and wp1_0.video_id=?
```

SQL 수는 데이터가 작은 기능 테스트에서 관찰한 값이다. 실행 계획과 지연은 측정하지 않았다. 시즌 수·장르 수가 늘어도 쿼리 수는 그대로인 구조이며, 항목 수가 늘 때의 비용은 별도 측정 대상이다.

## 테스트

`WorkDetailAndPlaybackIntegrationTest` 15개. 전체 통합 테스트 72개 통과(`./scripts/check.sh`).

- 영화 상세의 필드 구성, 날짜 형식(`2026-03-01`), 포스터 주소, 장르 이름순, `seasons=[]`, 본편 길이.
- 드라마 상세: 시즌 3을 시즌 2보다 먼저 넣어도 번호순. 초안 회차만 있는 시즌 2는 제외. `movieVideo` 필드가 `null`로 존재.
- 초안 작품, 보관 작품, 없는 ID는 404. 비로그인은 401.
- 회차 목록: 회차 2를 1보다 먼저 넣어도 번호순, 초안 회차 제외, size=1에서 hasNext. 공개 회차 없는 시즌은 200 빈 목록. 초안 작품의 시즌·없는 시즌은 404. `status` 인자는 400.
- 재생 정보: 본인 기록(720초, version 3) 반환. 다른 회원이 같은 작품의 다른 회차에 남긴 기록은 보이지 않고 `{0, null}`. 조회 후 기록 수·version 변화 없음.
- 초안 회차, 초안 작품의 공개 회차, 보관 작품의 공개 영상, 없는 영상은 재생 정보 404.

## 정한 사항·한계

- 공개 영화에 공개 본편이 없으면 `movieVideo=null`을 반환한다. 마지막 공개 영상을 보관하면 작품도 보관하는 규칙은 후속 관리자 API 설계에 포함돼 있다. 현재 이 상태 전환은 구현하지 않았다.
- 작품 상세는 캐시하지 않았다. 목록 캐시처럼 효과를 측정한 근거가 없기 때문이다.
- 영상 공개 시 파일 존재·길이 확인, 미디어 요청 권한 확인(Nginx `X-Accel-Redirect`), Range/HEAD 검증은 아직 하지 않았다.
