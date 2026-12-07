# Make 'N' Break — online

A web version of the Ravensburger building game *Make 'N' Break*: look at the card, rebuild the
building from 10 wooden blocks before the timer runs out. Blocks obey a balance rule, so a careless
move makes the tower collapse.

* **Online rooms** for 2–4 players: create a room, share the 4-letter code or invite link, chat, play.
* **Server-run game**: the Java server owns the rules (balance, cards, timer, scoring). Browsers only
  send moves, so scores cannot be faked, and every player watches the builder live.
* **Accounts** (salted PBKDF2 passwords, HttpOnly session cookies), **profiles** with match history,
  a **leaderboard** (wins, points, solo training) and an **admin dashboard** (statistics, ban, promote,
  delete accounts, close rooms).
* **Same-screen mode** and practice still work without an account.
* English and German, desktop and phone.

The backend is plain **Java 21** with no external libraries: HTTP server, JSON, password hashing and
live updates all use only the JDK. Every class is written for this project, which makes the code easy
to explain and to defend in an exam.

> Make 'N' Break is a trademark of Ravensburger. This is a non-commercial student project; the rules
> are written in our own words and the 80 cards are generated, not copied.

---

## 1. Run it on your computer

You need a JDK 21 or newer (`java -version`).

```sh
./build.sh                           # Windows: build.cmd
java -jar build/make-n-break.jar     # → http://localhost:8080
./test.sh                            # Windows: test.cmd — 22 tests
```

The **first account you register becomes the admin**. You can also set the admin with environment variables.

| Variable | Default | Meaning |
|---|---|---|
| `PORT` | `8080` | HTTP port |
| `DATA_DIR` | `./data` | where `users.json` and `matches.json` are stored |
| `ADMIN_USER`, `ADMIN_PASSWORD` | – | creates this admin account at start-up (recommended online) |
| `STATIC_DIR` | – | serve the web files from a folder (e.g. `src/main/resources/public`) so edits show without rebuilding |

**IntelliJ IDEA:** *File → Open* the folder. Mark `src/main/java` as *Sources Root*,
`src/main/resources` as *Resources Root* and `src/test/java` as *Test Sources Root*. Then run
`com.makenbreak.App` (the server) or `com.makenbreak.TestRunner` (the tests), with the project
folder as the working directory.

To try multiplayer on one computer, open a second browser profile or a private window. Each window
needs its own login.

## 2. Put it on the internet (Render)

1. Push this folder to a GitHub repository.
2. Go to [render.com](https://render.com) and choose **New → Blueprint**, then pick the repository.
   `render.yaml` sets up a Docker web service. (Alternatively, use **New → Web Service → Docker** by hand.)
3. Enter `ADMIN_USER` and `ADMIN_PASSWORD` when Render asks for them.
4. Render builds the `Dockerfile`, which compiles the project and **runs all tests**: a failing test
   stops the deploy. You then get a link like `https://make-n-break.onrender.com`.

**Important about the free plan:** a free Render service falls asleep after 15 minutes without
visitors, and the first visit afterwards takes up to a minute. Render also deletes its files whenever the
service restarts or sleeps, so accounts, statistics and match history start empty again. That
is fine for a demo. To keep the data, use a paid instance and attach a persistent disk at `/var/data`
(already prepared in `render.yaml`; uncomment the `disk` block). Any host that runs Docker works the
same way, e.g. Railway or Fly.io with a volume mounted at `/var/data`.

## 3. How it works

```mermaid
flowchart LR
  subgraph Browser
    UI[app.js / game.js<br>canvas + UI]
  end
  subgraph "Java server"
    R[Router] --> C[Controllers]
    C --> US[UserService]
    C --> RM[RoomManager]
    RM --> Room
    Room --> Game
    Game --> Board & CardSupply
    Room -- game over --> MS[MatchService]
    US --> UR[(users.json)]
    MS --> MR[(matches.json)]
  end
  UI -- "POST /api/… (JSON)" --> R
  Room -- "Server-Sent Events<br>(new state after every move)" --> UI
```

* The builder's browser shows a move at once (it runs the same physics in `core.js`), sends it with
  `POST /api/rooms/{code}/action`, and the server checks it with its own Java copy of the rules.
* After every change the room pushes the complete new state to every open browser through
  **Server-Sent Events** (`GET /api/rooms/{code}/events`), a plain HTTP stream the JDK server can
  send. Each live connection uses a cheap **virtual thread** (Java 21).
* The server's clock ends the turn. If nobody rolls the die for 30 s (for example because the
  builder lost the connection), the server rolls and starts the timer itself, so a game never hangs.
* The Java deck generator gives exactly the same 80 cards as the JavaScript one. A test compares
  both decks card by card.

### Packages

| Package | What it contains |
|---|---|
| `model` | the physical game: `Block`, `Board`, `Physics` (balance rule), `Card`, `CardGenerator`, `Deck` |
| `game` | the rules and flow: `Game` (state machine), `Turn`, `GamePlayer`, `ScoringRule`, `CardSupply`, `GameEvent` |
| `room` | online tables: `Room` (lobby, chat, live updates), `RoomManager` (codes, clock, clean-up) |
| `user` | accounts: `User`, `UserService`, `PasswordHasher`, `SessionManager`, `UserRepository` |
| `match` | finished games: `MatchRecord`, `MatchRepository`, `MatchService` |
| `persistence` | `Repository<T>` interface and the generic `JsonFileRepository<T>` |
| `http` | a small web framework: `Router`, `Request`, `Response`, `StaticFiles`, `SseStream`, `HttpException` |
| `api` | REST controllers: auth, rooms, profiles, leaderboard, admin |
| `json` | a strict JSON reader/writer |

## 4. OOP concepts: where to find them

| Concept | Where in the code |
|---|---|
| **Encapsulation** | `Board` only changes through `place` / `lift` / `clear`, so the balance rule always holds. `User` never exposes the password, only its hash. `Game` checks every move (`requireBuilder`, `requirePhase`). |
| **Inheritance** | `UserRepository` and `MatchRepository` extend `JsonFileRepository<T>`. All controllers extend `Controller`. `HttpException.NotFound`, `Forbidden`, … extend `HttpException`. `CardSupply.Shared` and `CardSupply.Levelled` extend `CardSupply`. |
| **Abstraction** | the abstract classes `Controller`, `CardSupply` and `JsonFileRepository`. The interfaces `Repository<T>`, `EventSink`, `ScoringRule`, `GameListener`, `RoomObserver`, `Handler`. |
| **Polymorphism** | `Game` asks a `ScoringRule` for a card's value without knowing the variant (`PrintedPoints` vs `OnePointEach`). `Room` sends to any `EventSink`; in tests it could be a fake. `Json.write` handles any `JsonWritable`. |
| **Interfaces + lambdas** | `Handler` routes are method references (`this::login`). `GameListener` is a lambda in `Room`. |
| **Generics** | `Repository<T extends Identifiable>`, `JsonFileRepository<T>`, `ParkMillerRandom.shuffle(List<T>, …)`. |
| **Enums with behaviour** | `Orientation` knows its width and height. `PlayerLevel` knows its deck. Also `Phase`, `Role`, `RoomStatus`. |
| **Records / immutability** | `Block`, `Placement`, `Bounds`, `GameSettings`, `PendingCard`, `MatchRecord`. Moving a block creates a new `Block`. |
| **Sealed types** | `GameEvent` is a `sealed interface` whose records are every kind of event. |
| **Exceptions** | the `HttpException` hierarchy and `GameException`. The `Router` turns them into JSON errors with the right status code. |

**Design patterns:** Repository and Template Method (`JsonFileRepository`), Strategy
(`ScoringRule`), Factory method (`CardSupply.create`), Observer (`GameListener`, `RoomObserver`,
`EventSink`), State machine (`Phase` in `Game`), and dependency injection by hand (`App` builds
every object once and connects them).

## 5. API

All bodies are JSON. State-changing calls must send `Content-Type: application/json` (CSRF protection).

| Method | Path | |
|---|---|---|
| POST | `/api/auth/register`, `/api/auth/login`, `/api/auth/logout` | account, sets the session cookie |
| GET | `/api/me` | the logged-in user and the room they are in |
| POST | `/api/me/profile`, `/api/me/password` | change display name / password |
| GET | `/api/users/{id}` | public profile + match history |
| GET / POST | `/api/rooms` | open rooms / create a room (`{"training":true}` for solo training) |
| GET | `/api/rooms/{code}` · `/api/rooms/{code}/events` | room state · live event stream |
| POST | `/api/rooms/{code}/join · leave · settings · level · start · lobby · kick · chat` | lobby |
| POST | `/api/rooms/{code}/action` | `{"type":"roll"}`, `start`, `place` (`id, o, cx, cy`), `lift` (`id`), `clear`, `reject`, `next` |
| GET | `/api/leaderboard?by=wins\|points\|training` · `/api/stats` · `/api/health` | public numbers |
| GET / POST | `/api/admin/overview` · `/api/admin/users` · `/users/{id}/ban\|role\|delete` · `/rooms/{code}/close` | admin only |

## 6. Security

Passwords are stored as PBKDF2-HMAC-SHA256 hashes with a random salt. Sessions are 256-bit random
tokens in an `HttpOnly; SameSite=Lax` cookie (also `Secure` behind HTTPS), and they end when a user
is banned or changes the password. Logins are locked after 8 wrong passwords (10 minutes), and one
address can create at most 10 accounts per hour. Request bodies are limited to 64 KB. Every response
carries a strict Content-Security-Policy and `nosniff` / `DENY` framing headers. All text from users
is escaped before it is shown, and the static file server refuses `..` paths.

## 7. Limits (and next steps)

* One server instance: rooms and sessions live in memory, so a restart logs everyone out (accounts
  stay). Several instances behind a load balancer would need a shared store such as Redis.
* JSON files suit a class project or a small community. Because the services only see the
  `Repository` interface, a `JdbcUserRepository` (PostgreSQL) could replace them without changing other code.
* The fonts load from Google Fonts. Without internet, the page falls back to system fonts.
