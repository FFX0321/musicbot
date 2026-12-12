# Music Bot

Discord 음악 봇과 웹 대시보드입니다. Java 17 이상과 Lavalink 4를 사용하며, Gradle Wrapper로 빌드합니다.


## 주요 기능

- `!` 접두사 기반 음악 명령어
- Lavalink를 통한 오디오 재생
- Discord OAuth 로그인 및 음악 제어 웹 대시보드

## 준비 사항

1. Java 17 이상 설치
2. Discord Developer Portal에서 봇 애플리케이션 생성 후 Bot Token 발급
3. 봇을 서버에 초대하고 `View Channels`, `Send Messages`, `Embed Links`, `Connect`, `Speak` 권한 부여
4. Bot 설정에서 **Message Content Intent** 활성화
5. Lavalink 4 릴리스의 `Lavalink.jar`를 `lavalink/`에 준비

Lavalink 설정 예시는 [`lavalink/application.example.yml`](lavalink/application.example.yml)입니다. 이를 `lavalink/application.yml`로 복사해 사용하세요. 예시 파일의 `server.password`는 봇 코드의 연결 암호와 일치해야 합니다. Lavalink가 `127.0.0.1:2333`에서 실행되어야 합니다. 예시 설정은 YouTube 플러그인을 Lavalink 시작 시 내려받도록 구성되어 있습니다.

## 환경 변수

`.env.example`을 `.env`로 복사하고 필요한 값을 설정합니다. `.env`는 비밀값을 포함하므로 Git에 올리지 마세요.

```dotenv
DISCORD_TOKEN=여기에_봇_토큰
DISCORD_OAUTH_CLIENT_ID=
DISCORD_OAUTH_CLIENT_SECRET=
DISCORD_OAUTH_REDIRECT_URI=http://127.0.0.1:9080/auth/callback
DASHBOARD_URL=http://127.0.0.1:9080
MANAGE_PASSWORD=
```

| 변수 | 필수 | 설명 |
| --- | --- | --- |
| `DISCORD_TOKEN` | 예 | Discord 봇 토큰 |
| `DISCORD_OAUTH_CLIENT_ID` | 아니요 | 웹 대시보드 OAuth 로그인을 쓸 때 앱의 Client ID |
| `DISCORD_OAUTH_CLIENT_SECRET` | 아니요 | OAuth Client Secret |
| `DISCORD_OAUTH_REDIRECT_URI` | 아니요 | Discord 앱에 등록한 OAuth callback 주소 |
| `DASHBOARD_URL` | 아니요 | `!대시보드` 명령어에 표시할 URL |
| `MANAGE_PASSWORD` | 아니요 | 대시보드의 관리자 기능 인증 암호 |

대시보드 OAuth를 사용하려면 Discord Developer Portal의 OAuth2 Redirects에 `DISCORD_OAUTH_REDIRECT_URI`와 동일한 주소를 등록하세요. OAuth 설정이 비어 있어도 봇과 기본 대시보드는 실행됩니다.

## 실행

저장소 루트에서 Lavalink를 먼저 실행합니다.

```sh
cp lavalink/application.example.yml lavalink/application.yml
java -jar lavalink/Lavalink.jar
```

다른 터미널에서 환경 파일을 준비하고 봇을 빌드 및 실행합니다.

```sh
cp .env.example .env
# .env에 DISCORD_TOKEN을 입력
./gradlew clean shadowJar
java -jar build/libs/musicbot.jar
```

Windows에서는 `cp` 대신 파일 복사 명령을 사용하고 Gradle 빌드 명령은 다음과 같이 실행합니다.

```powershell
Copy-Item .env.example .env
Copy-Item lavalink/application.example.yml lavalink/application.yml
.\gradlew.bat clean shadowJar
java -jar build\libs\musicbot.jar
```

Linux/macOS에서는 `bot.sh`로 백그라운드 실행을 관리할 수 있습니다.

```sh
./bot.sh start
./bot.sh status
./bot.sh logs
./bot.sh stop
```

Linux 서버에서 Docker Compose를 쓸 수도 있습니다. 먼저 위 Lavalink 준비 단계를 완료하고 `.env`에 `DISCORD_TOKEN`을 설정한 뒤 실행합니다. Compose 구성은 host network를 사용하므로 Linux 환경을 기준으로 합니다.

```sh
docker compose up -d --build --remove-orphans
docker compose logs -f
docker compose down
```

기본 대시보드는 `http://127.0.0.1:9080`에서 제공됩니다. 서버 외부에 공개할 때는 HTTPS reverse proxy를 사용하고 OAuth redirect 및 `DASHBOARD_URL`을 실제 도메인으로 설정하세요.

## 명령어

봇이 읽을 수 있는 텍스트 채널에서 사용합니다. 음악 재생 명령 전에 봇 사용자도 음성 채널에 입장해야 합니다.

| 명령어 | 기능 |
| --- | --- |
| `!입장` | 사용자가 접속한 음성 채널에 봇 입장 |
| `!재생 <검색어 또는 URL>` | 음악 검색/재생 또는 대기열 추가 |
| `!스킵` | 현재 곡 건너뛰기 |
| `!일시정지` / `!재개` | 일시정지 및 재개 |
| `!현재곡` | 현재 재생 중인 곡 확인 |
| `!대기열` | 대기열 확인 |
| `!볼륨 <0-100>` | 재생 볼륨 변경 |
| `!반복 <모드>` | 반복 모드 설정 |
| `!퇴장` | 음성 채널에서 봇 퇴장 |
| `!대시보드` | 대시보드 주소 표시 |

## 보안 및 로컬 파일

- `.env`, `lavalink/application.yml`, 로그, 빌드 결과물, PID 파일, 로컬 Lavalink 바이너리 및 개인 데이터는 공개 저장소에 포함하지 않습니다.
- 토큰이나 비밀값을 실수로 공개 저장소에 올렸다면 파일을 지우는 것만으로는 충분하지 않습니다. Discord Developer Portal에서 해당 자격 증명을 즉시 재발급하고, 이전 커밋에도 값이 포함됐는지 확인하세요.
- Lavalink 기본 포트와 대시보드 포트는 로컬 전용으로 유지하고, 공개 네트워크에서는 방화벽과 HTTPS reverse proxy를 구성하세요.


## Updates
### 2026-12-13
한국어 명령어 입력 지원
ex.)
!재생 -> !wotod
!대기열 -> !eorlduf
