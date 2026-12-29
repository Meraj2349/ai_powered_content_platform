# Test-Driven Development and Test Strategy (React SPA + Spring Boot/MongoDB API + FastAPI/LLM service)

*Evidence basis (read first).* Researched 2026-12-29.
- **Read directly:** official docs of Spring Boot 3.5.16, Testcontainers, FastAPI, Vitest, Playwright, Pact, MSW and Testing Library, taken from the projects' public documentation repositories (links below go to the published or repository page). Versions came from the Maven Central, npm and PyPI registries on that date.
- **Read only as search extracts:** all academic papers, and pages by Beck, Fowler, Google and Anthropic. Those sites were not reachable from the research session. Items marked **[extract]** should be opened before being quoted verbatim.
- **Project observations** (marked *Repo*) come from reading the working tree. No code was changed and no test suite was run.

## What does the evidence say about TDD's effect on defects and productivity?

### Takeaway
Industrial case studies report large defect reductions at a cost in development time, but controlled experiments and replications find small or no quality gain over disciplined test-last work. The best-supported practical lesson is to work in small, steady, tested steps; strict test-first ordering has weaker support.

### Cited Findings
**Positive**
- Four industrial teams (Microsoft and IBM) had 40-90% lower pre-release defect density than comparable non-TDD projects [extract] — [Nagappan et al. 2008](https://doi.org/10.1007/s10664-008-9062-z), figures via [InfoQ](https://www.infoq.com/news/2009/03/TDD-Improves-Quality). Microsoft Research's own article says 60-90%, so the lower bound differs by source — [Microsoft Research](https://www.microsoft.com/en-us/research/blog/exploding-software-engineering-myths/)
- The same teams took 15-35% longer [extract] — [Microsoft Research](https://www.microsoft.com/en-us/research/blog/exploding-software-engineering-myths/). That figure is a project managers' estimate, not a measurement — [Never Work in Theory](https://neverworkintheory.org/2012/01/25/realizing-quality-improvement-through-test-driven-development.html)
- A review of earlier studies says 76% found a significant internal-quality gain, 88% a meaningful external-quality gain, and about 44% lower productivity [extract] — [Karac & Turhan 2018](https://www.researchgate.net/publication/326239274_What_Do_We_Really_Know_about_Test-Driven_Development)

**Mixed or negative**
- A family of 12 experiments found iterative test-last slightly better than TDD on external quality, with a difference the authors call not relevant. Scope: TDD novices on toy tasks. The authors note that short experiments may miss benefits that need long exposure [extract] — [Santos et al. 2020/21](https://arxiv.org/pdf/2011.11942v1)
- An external replication found no evidence that TDD improves external quality or productivity over test-last [extract; the authors were not confirmed from the extract] — [Brunel repository](https://bura.brunel.ac.uk/bitstream/2438/14600/1/FullText.pdf)
- In 82 data points from 39 professionals, quality and productivity were associated mainly with *granularity* (short cycles) and *uniformity* (steady rhythm). Test-first *sequence* had no important association. Refactoring effort was negatively associated with both, which the authors think may reflect refactoring mixed into other work [extract] — [Fucci et al., "A Dissection of the TDD Process"](https://arxiv.org/abs/1611.05994v1)
- A dedicated paper argues that TDD research is inconclusive — [arXiv 2007.09863](https://arxiv.org/pdf/2007.09863)

### Inferences
- Justify TDD to the team as a way to get small steps, fast feedback and regression protection. Do not promise a "40-90% fewer bugs" result: that comes from four non-randomised case studies.
- Do not police test-first order. Enforce what can be observed: small pull requests, and behaviour changes that arrive with tests.
- Keep refactoring in separate commits. This fits both the Fucci result and Beck's advice below.

### Gaps
- No study found covers this stack, LLM-backed features, or two- to three-person teams.
- The Rafique & Misic (2013) meta-analysis (25 studies) was seen only through secondary mentions, so no effect sizes are given.

## How is TDD best practised?

### Takeaway
Use Beck's test-list loop inside an outer acceptance test per user-visible slice. For existing untested code, write characterization tests before changing behaviour.

### Cited Findings
- **Canon TDD loop:** (1) list the test scenarios; (2) turn exactly one into a concrete, runnable test; (3) make it, and all earlier tests, pass; (4) optionally refactor; (5) repeat until the list is empty [extract] — [Kent Beck, Canon TDD](https://newsletter.kentbeck.com/p/canon-tdd); steps also summarised [here](https://ready-to-release.github.io/eac/explanation/specifications/concepts/canon-tdd-workflow)
- **Mistakes Beck names:** tests without assertions written only for coverage; converting the whole list into tests before making any pass; deleting assertions to appear green; mixing refactoring into making a test pass [extract] — [Canon TDD](https://newsletter.kentbeck.com/p/canon-tdd)
- **It is not a rulebook:** Beck says the aim is to clarify what TDD is, not to criticise other workflows [extract] — [Test & Code transcript](https://testandcode.com/episodes/212-canon-tdd-by-kent-beck/transcript)
- **Outside-in:** Freeman and Pryce apply TDD at multiple levels, develop "from the inputs to the outputs", and advise "unit-test behavior, not methods" [extract] — [GOOS, publisher page](https://www.oreilly.com/library/view/growing-object-oriented-software/9780321574442)
- **Characterization tests** capture what the code actually does. Put the code in a harness, write an assertion you expect to fail, let the failure reveal the real output, then assert that [extract] — [InfoQ on Feathers](https://www.infoq.com/news/2007/03/characterization-testing); [Wikipedia](https://wikipedia.com/wiki/Characterization_test)

### Inferences
**Recommended loop per user story**
1. Write 3-8 scenarios in the issue or PR description. That is the test list.
2. *Outer loop:* write one failing acceptance test at the API boundary (MockMvc or `TestClient`). Use a Playwright test instead only when the story is one of the few critical journeys.
3. *Inner loop:* red, green, refactor on domain and service code, one scenario at a time.
4. The outer test turns green. Commit refactoring separately, then open the PR.

**Bug fix:** reproduce it with a failing test at the lowest level that shows it, then fix it.

**Untested code:** characterize only the behaviour about to change. If a characterized behaviour is itself a bug, record it, then change test and code together in a separate commit.

**When to skip test-first:** spikes, visual styling and prompt exploration. Discard the spike or add tests before merge.

*Repo:* the existing `ApiIntegrationTest` and `test_generation.py` already work well as outer-loop tests. The missing layers are fast inner-loop tests in Java and any frontend tests at all.

### Gaps
- The terms "walking skeleton" and "double loop" are commonly attributed to GOOS, but the extracts did not confirm them.

## What is recommended for Spring Boot 3.5 + MongoDB, FastAPI and React?

### Takeaway
Keep a real MongoDB for persistence and API tests, plain unit tests for logic, fakes at the external boundaries, and a handful of browser tests. Two version facts matter most: Spring Boot 3.5 has left open-source support, and MSW 3 does not accept the project's current TypeScript 5.8.

### Cited Findings
#### Spring Boot / MongoDB
- Open-source support for Boot 3.5 ended 2026-06-30; the last OSS release is [3.5.16 (2026-06-25)](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/). The end date comes from third-party trackers [extract] — [HeroDevs](https://www.herodevs.com/blog-posts/spring-boot-3-5-is-officially-end-of-life-here-is-what-that-means-for-teams-still-running-it), [endoflife.ai](https://endoflife.ai/spring-boot/3.5). One source puts 4.0's OSS support ending at the end of 2026 and 4.1's on 2027-07-31. The newest release on Maven Central is [4.2.1](https://repo1.maven.org/maven2/org/springframework/boot/spring-boot/maven-metadata.xml)
- `@WebMvcTest` loads only the MVC layer, is typically limited to one controller, and uses `@MockitoBean` for collaborators. It auto-configures `MockMvc` and the AssertJ-based `MockMvcTester` — [Spring Boot testing docs](https://docs.spring.io/spring-boot/3.5/reference/testing/spring-boot-applications.html)
- `@DataMongoTest` configures `MongoTemplate`, `@Document` classes and repositories, and excludes ordinary `@Component`s. `@RestClientTest` does the equivalent for REST clients — [same docs](https://docs.spring.io/spring-boot/3.5/reference/testing/spring-boot-applications.html)
- Several `@...Test` slice annotations cannot be combined in one test. Application contexts are cached while configuration is identical — [same docs](https://docs.spring.io/spring-boot/3.5/reference/testing/spring-boot-applications.html)
- `@ServiceConnection` creates the connection details from a container and overrides connection properties; `MongoDBContainer` is supported — [Spring Boot Testcontainers docs](https://docs.spring.io/spring-boot/3.5/reference/testing/testcontainers.html)
- Prefer containers declared as Spring beans over JUnit `@Container` fields. JUnit stops static containers after each class, which can break a cached context that still depends on them — [same docs](https://docs.spring.io/spring-boot/3.5/reference/testing/testcontainers.html)
- MongoDB multi-document transactions need a replica set, which `MongoDBContainer` was built to provide — [Testcontainers MongoDB module](https://github.com/testcontainers/testcontainers-java/blob/main/docs/modules/databases/mongodb.md)
- **Docker 29 trap:** it raised the minimum API version to 1.44, which breaks older Testcontainers. One source says 1.x users need at least 1.21.4 [extract] — [Docker forum](https://forums.docker.com/t/testcontainer-stopped-working-after-updating-docker-desktop-to-v4-56-0/150823/2). A Boot issue had expected a fix only in 2.x — [spring-boot#48104](https://github.com/spring-projects/spring-boot/issues/48104). Boot [3.5.0 manages 1.21.0](https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-dependencies/3.5.0/spring-boot-dependencies-3.5.0.pom); Boot [3.5.16 manages 1.21.4](https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-dependencies/3.5.16/spring-boot-dependencies-3.5.16.pom)

#### FastAPI / Python
- `app.dependency_overrides` swaps a dependency for a test one. The docs' own example is an external provider that charges per request: test it once, not in every test. Reset the dict afterwards — [FastAPI docs](https://fastapi.tiangolo.com/advanced/testing-dependencies/)
- mongomock's own README calls testing against a real MongoDB "obviously the best approach"; the library exists to avoid the setup cost. Its latest release, 4.3.0, dates from 2024-11-16 — [PyPI mongomock](https://pypi.org/project/mongomock/)

#### React
- Vitest recommends MSW for network mocking, because it intercepts requests without changing application code — [Vitest: mocking requests](https://vitest.dev/guide/mocking/requests)
- Simulated DOMs (jsdom, happy-dom) can give false positives or negatives. Vitest browser mode does not replace a standalone end-to-end runner — [Vitest: why browser mode](https://vitest.dev/guide/browser/why)
- Testing Library: "The more your tests resemble the way your software is used, the more confidence they can give you" — [Guiding principles](https://testing-library.com/docs/guiding-principles)
- Playwright: test user-visible behaviour, isolate tests, prefer role-based locators, and do not test third parties; stub them with `page.route` — [Playwright best practices](https://playwright.dev/docs/best-practices)

#### Versions checked 2026-12-29
| Tool | Latest | Compatibility with this stack |
|---|---|---|
| [Vitest](https://registry.npmjs.org/vitest/latest) | 5.1.2 | Needs Vite >=6.4 and Node >=22.12; fits Vite 7 / Node 22 |
| [MSW](https://registry.npmjs.org/msw/latest) | 3.0.13 | Peer TypeScript >=5.9: npm **refuses** it with TS 5.8.3. [2.15.0](https://registry.npmjs.org/msw/2.15.0) accepts TS >=4.8 |
| [React Testing Library](https://registry.npmjs.org/@testing-library/react/latest) | 16.3.3 | Supports React 19; install `@testing-library/dom` too |
| [Playwright](https://registry.npmjs.org/@playwright/test/latest) | 1.66.1 | Node >=20 |
| [jsdom](https://registry.npmjs.org/jsdom/latest) | 31.3.0 | Needs Node 22.22.2+ on the 22 line |
| [openapi-typescript](https://registry.npmjs.org/openapi-typescript/latest) | 7.13.0 | Peer TypeScript 5.x; npm's latest [TypeScript is 7.1.2](https://registry.npmjs.org/typescript/latest), so stay on 5.x |
| [Stryker](https://registry.npmjs.org/@stryker-mutator/core/latest) | 10.3.0 | Runner peer is Vitest >=2 |
| [Testcontainers Java](https://repo1.maven.org/maven2/org/testcontainers/testcontainers/maven-metadata.xml) | 2.0.5 | Use Boot-managed 1.21.4 on Boot 3.5.16. The 2.x MongoDB artifact is named `testcontainers-mongodb` |
| [ArchUnit](https://repo1.maven.org/maven2/com/tngtech/archunit/archunit/maven-metadata.xml) | 1.5.1 | Compatibility not separately verified |
| [springdoc](https://repo1.maven.org/maven2/org/springdoc/springdoc-openapi/2.10.3/springdoc-openapi-2.10.3.pom) | 3.3.1 / 2.10.3 | Use **2.10.3** (built on Boot 3.5.16); 3.3.1 is built on Boot 4.2 |
| [PIT](https://repo1.maven.org/maven2/org/pitest/pitest-maven/maven-metadata.xml) | 1.31.1 | Needs [pitest-junit5-plugin 1.2.3](https://repo1.maven.org/maven2/org/pitest/pitest-junit5-plugin/1.2.3/pitest-junit5-plugin-1.2.3.pom), which was built against JUnit 5.9; try it on Boot's JUnit 5.12 first |
| [pytest](https://pypi.org/project/pytest/) | 9.2.0 | Python >=3.10. *Repo* pins 8.3.4 |
| [mutmut](https://pypi.org/project/mutmut/) | 3.10.0 | Python >=3.10; mutates code inside functions only |
| [testcontainers-python](https://pypi.org/project/testcontainers/) | 4.16.0 | Python >=3.10 |
| [Schemathesis](https://pypi.org/project/schemathesis/) | 4.36.5 | Python >=3.11 |

An npm lockfile-only install in a scratch copy confirmed that Vitest 5.1.2, MSW 2.15.0, jsdom 31.3.0, Playwright 1.66.1, openapi-typescript 7.13.0 and Stryker 10.3.0 resolve together on the project's Vite 7, React 19.1.1 and TypeScript 5.8.3. This checks dependency resolution only; no tests were run with them.

### Inferences
**What to test where**
| Level | Java API | Python service | SPA |
|---|---|---|---|
| Unit (most tests, no I/O) | JUnit 5 + AssertJ on readiness calculation, stale-job rule, validation, authorisation decisions | pytest on topic parsing, clamping of times, fallback choice | Vitest on pure helpers and hooks |
| Component / slice | `@DataMongoTest` for custom queries and unique indexes; `@WebMvcTest` only for awkward validation or error mapping; client test for the AI call | `TestClient` with fake LLM, fake video search | Page tests with Testing Library + MSW: loading, error, empty, success |
| Integration | `@SpringBootTest` + MockMvc + real MongoDB | Persistence against real MongoDB | - |
| Architecture | ArchUnit | Optional import rules | ESLint import rules |
| End to end | 3-5 Playwright journeys across the running system, with a fake AI provider: sign in; generate a course and see it finish; enrol and track progress; admin access denied to learners | | |

- **Do not rewrite `ApiIntegrationTest` into slices.** It exercises security, persistence and HTTP together. Add slices only where a full-context test is slow or cannot reach a case.
- **Testcontainers gives local/CI parity.** *Repo:* tests currently need MongoDB on localhost:27017, which CI supplies as a service container. A shared `@TestConfiguration` with a `@Bean @ServiceConnection MongoDBContainer` removes that manual step, pinned to the `mongo:8` image CI uses.
- **Check transaction behaviour explicitly.** *Repo:* some controllers use `@Transactional`; a standalone `mongo:8` service cannot run multi-document transactions, so rollback is not demonstrated by the present CI. Test it on a replica set or stop relying on it.
- **Starter ArchUnit rules:** controllers do not access repositories directly; services do not depend on controllers; feature packages have no cycles. Freeze existing violations and stop new ones.
- **FastAPI seams:** *Repo:* no `Depends(` was found under `ai-analyzer/src`, and tests patch module attributes. Injecting `get_database`, an `LlmClient` and a `VideoSearch` would let tests use `dependency_overrides`.
- **mongomock is acceptable for speed**, but add a small real-MongoDB suite for anything using indexes, atomic updates or aggregation.
- **Start the frontend with** Vitest 5, MSW 2.15, Testing Library and Playwright. Move to MSW 3 after upgrading to TypeScript 5.9.
- **Upgrade Boot first:** 3.5.0 to 3.5.16 is a low-risk step and brings the Testcontainers fix. Plan a separate move to a supported 4.x line, with the test suite in place as its safety net.

### Gaps
- ArchUnit's docs were not read, so its "freeze" feature is stated from general knowledge.
- The official Spring support page was not reachable; verify the support dates there.
- PIT with JUnit 5.12, and Stryker with Vitest 5, were not executed.

## How should teams test code that calls LLMs?

### Takeaway
Split the problem in two. Everything around the model is ordinary deterministic code and is tested on every PR with fakes. Model quality is measured by a separate, versioned evaluation set run on prompt or model changes and on a schedule.

### Cited Findings
- **Evaluation set size:** 20-50 simple tasks drawn from real failures is "a great start"; evals get harder to build the longer you wait [extract] — [Anthropic, Demystifying evals](https://www.anthropic.com/research/demystifying-evals-for-ai-agents)
- **Evals are not unit tests:** a task that passes one run may fail the next, so run repeated trials [extract] — [same article](https://www.anthropic.com/research/demystifying-evals-for-ai-agents). Commentators report it also advises grading the result rather than the path, and reading transcripts to check graders — [Arize](https://arize.com/blog/ai-agent-evaluation-how-to-build-evals-you-can-trust/)
- **Schema enforcement:** Gemini structured output accepts JSON Schema, works with Pydantic, and supports `minimum`/`maximum` and `anyOf`. Google's example validates the reply with `model_validate_json` [extract] — [Google blog](https://blog.google/innovation-and-ai/technology/developers-tools/gemini-api-structured-outputs/). Config key names differ between API variants — [Gemini docs](https://ai.google.dev/gemini-api/docs/structured-output)
- **Recorded responses:** `pytest-recording` (VCR.py) replays HTTP traffic, defaults to record mode `none` so unintended calls are not made, can block network access, and can filter the `authorization` header — [PyPI pytest-recording](https://pypi.org/project/pytest-recording/)
- **Recordings drift:** Fowler describes a separate suite that calls the real service to check recorded answers still match [extract] — [Self Initializing Fake](https://www.martinfowler.com/bliki/SelfInitializingFake.html). Such tests need not run in the normal pipeline; a failure should trigger a task rather than necessarily break the build [extract] — [Contract Test](https://martinfowler.com/bliki/ContractTest.html)

### Inferences
**Four layers**
| Layer | Runs | Contents |
|---|---|---|
| 1. Fakes | Every PR | Fake `LlmClient` and `VideoSearch`. Cover valid reply, malformed JSON, wrong types, out-of-range choice, invented URL, empty reply, timeout, quota error, key rotation |
| 2. Recorded | Every PR, few | 2-3 scrubbed real responses to check adapter parsing |
| 3. Live smoke | Nightly / manual | One real LLM call and one real video search; opens an issue on failure |
| 4. Evaluation | On prompt/model change, and weekly | 20-50 subject/level cases, several trials each |

- **A valid schema is not a valid answer.** Follow it with semantic checks: the chosen video was in the candidate list, start < end <= duration, topics are unique and within count limits. *Repo:* existing tests already cover invented URLs, end-time clamping and three unusable replies.
- **Add property-based tests** (Hypothesis) for parsers: any string in must give a valid object or a controlled error, never a crash.
- **Evaluation measures for this product:** share of runs yielding a usable course; prerequisite order plausible; video matches topic and level; duplicate topics; latency; cost per course. Use code checks first, a small human-labelled sample second, and an LLM judge only once it agrees with those labels.
- **Gate evaluations on regression against a stored baseline**, not on every case passing.
- **Never assert exact model wording** in a PR test. Give layers 3 and 4 a spend cap and their own key; never expose that key to PRs from forks.
- Scrub query strings as well as headers from recordings. API keys can appear in either.

### Gaps
- No rigorous study was found comparing fakes, recordings and evaluations for defect detection. The layering above is engineering judgement.
- Hypothesis is recommended from general knowledge; only its availability ([6.179.0](https://pypi.org/project/hypothesis/)) was checked.

## How should the contract between the Java API, Python service and SPA be tested?

### Takeaway
With one small team and one repository, use OpenAPI as the contract, generate SPA types from it, and fail CI on drift. Hold Pact in reserve until services are deployed independently or owned by separate teams.

### Cited Findings
- Pact is most valuable when you control both sides, both are under active development, and consumer needs drive the provider. It suits intra-organisation microservices and finds incompatibility before deployment without slow end-to-end tests — [Pact: when to use](https://docs.pact.io/getting_started/what_is_pact_good_for)
- Pact is not meant for functional testing, for providers whose other side does not use Pact, or as a general stub in browser tests — [same page](https://docs.pact.io/getting_started/what_is_pact_good_for)
- FastAPI generates OpenAPI 3.1 automatically, so consuming tools must support 3.1. Its docs show Hey API for TypeScript clients and OpenAPI Generator for many languages — [FastAPI: generating SDKs](https://fastapi.tiangolo.com/advanced/generate-clients/)
- Schemathesis generates requests from an OpenAPI schema and finds 500 errors, undocumented responses and validation bypasses. It sends real writes, so do not aim it at production — [PyPI Schemathesis](https://pypi.org/project/schemathesis/)
- Current Pact libraries: [pact-python 4.3.0](https://pypi.org/project/pact-python/) (Python >=3.11), [Pact JVM JUnit 5 provider 4.7.7](https://repo1.maven.org/maven2/au/com/dius/pact/provider/junit5/maven-metadata.xml), [pact-js 17.1.6](https://registry.npmjs.org/@pact-foundation/pact/latest) (Node >=22)

### Inferences
**SPA to Java API**
1. Replace untyped responses with DTO records. *Repo:* about 70 of 76 `ResponseEntity<...>` occurrences in the backend use `Map`, `Object` or `?`. OpenAPI generated from those would be nearly empty, so **typed DTOs are a prerequisite**. Do it endpoint by endpoint, with `ApiIntegrationTest` as the characterization test.
2. Export the spec with springdoc 2.10.3 and commit it.
3. Generate types with openapi-typescript; use the same types in MSW handlers so mocks cannot drift silently.
4. CI regenerates spec and types and fails on `git diff --exit-code`. Then `tsc` finds broken callers.

**Java API to Python service**
- *Repo:* `CoursePathService` posts to `/api/v1/generate-course-path` and reads the reply as a raw `Map`, checking `success`. This is the least protected boundary.
- Commit FastAPI's `openapi.json`. Add example request/response JSON files in a shared folder. The Python test proves the service accepts and produces them; the Java test proves its typed client sends and reads the same files. This gives most of Pact's value without a broker.
- Cover errors too: 400, 401 (API key), 202, timeout, and malformed reply.

**Shared MongoDB is also a contract.** *Repo:* the Python service writes user, course, topic, progress and job documents that Java reads. HTTP tests cannot see a renamed field there. Add one test in which documents written by Python are loaded through the Java entities, or let Python return results and make Java the only writer.

**Adopt Pact when** the services get separate release schedules or owners, or a second consumer appears. **Run Schemathesis** nightly against an ephemeral environment, moving it to PRs once clean.

### Gaps
- No empirical comparison of Pact and schema-diff checks for small teams was found.

## What CI gates are sensible, and what is known about their value?

### Takeaway
Block merges on fast deterministic tests, contract drift and architecture rules. Use coverage to find untested changes, not as proof of quality. Use mutation testing on a few critical modules. Treat flaky tests as defects with a deadline.

### Cited Findings
**Coverage**
- Controlling for suite size, the correlation between coverage and effectiveness is low to moderate, and stronger coverage types add no further insight. Coverage helps find under-tested code but is a poor quality target [extract] — [Inozemtseva & Holmes 2014](https://cs.ubc.ca/~rtholmes/papers/icse_2014_inozemtseva.pdf); [summary](https://neverworkintheory.org/2021/09/24/coverage-is-not-strongly-correlated-with-test-suite-effectiveness.html)
- Google's general guideline is 60% "acceptable", 75% "commendable", 90% "exemplary", with no single ideal number and diminishing gains [extract] — [Google Testing Blog 2020](https://testing.googleblog.com/2020/08/code-coverage-best-practices.html)

**Mutation testing**
- Google mutates only changed lines during code review because whole-codebase analysis is infeasible at its scale. Developers first judged 85% of reported mutants unproductive; filtering raised the productive share from 15% to 89% [extract] — [Practical Mutation Testing at Scale](https://arxiv.org/pdf/2102.11378)
- Developers with longer exposure wrote more and better tests, and mutants were coupled with real faults [extract] — [Petrovic et al. 2021](https://arxiv.org/abs/2103.07189v1)

**Flaky tests**
- At Google, about 84% of observed pass-to-fail transitions involved a flaky test; about 16% of tests showed some flakiness; about 1.5% of runs were flaky [extract] — [Google Testing Blog 2016](https://testing.googleblog.com/2016/05/)
- Leading causes in open-source projects: async waits 45%, concurrency 20%, test-order dependency 12% [extract, secondhand] — [Luo et al. as cited in arXiv 1906.00673](https://arxiv.org/pdf/1906.00673)
- Fowler: quarantine flaky tests, fix them soon, and use a mechanism to stop them being forgotten [extract] — [Eradicating Non-Determinism in Tests](https://www.martinfowler.com/articles/nonDeterminism.html). A cap of about 8 is reported secondhand — [Artsy](https://artsy.github.io/blog/2014/01/30/isolating-spurious-and-nondeterministic-tests)
- Playwright does not retry by default. With retries it labels fail-then-pass tests "flaky" — [Playwright retries](https://playwright.dev/docs/test-retries). `failOnFlakyTests` fails the run on them — [TestConfig](https://playwright.dev/docs/api/class-testconfig)

### Inferences
*Repo today:* CI runs lint and build for the SPA, `./mvnw verify` with a MongoDB service, `pytest`, and a hidden-code check. There are no frontend tests, coverage, contract, architecture or end-to-end gates. `deploy-fast-api.yml` deploys on push to a branch without depending on the CI tests.

**Proposed gates** (numbers are starting judgements, not research findings)
| When | Check | Blocks? |
|---|---|---|
| Every PR | Lint, type check, build; unit, slice and integration tests in all three parts | Yes |
| Every PR | OpenAPI and generated-type drift; shared examples pass on both sides | Yes |
| Every PR | ArchUnit (existing violations frozen) | Yes |
| Every PR | 3-5 Playwright journeys, Chromium only, fake AI provider | Yes, once stable for two weeks |
| Every PR | Coverage of **changed** lines about 80%; total may not fall | Warn for a month, then block |
| Weekly | PIT / mutmut / Stryker on named critical modules | No; review survivors |
| Nightly | Live provider smoke, Schemathesis | No; opens an issue |
| Prompt/model change | Evaluation set against baseline | Yes, on clear regression |
| Deploy | Requires green CI on the same commit | Yes |

- **Mutation targets:** authentication and authorisation, progress/readiness calculation, and LLM-response parsing. Skip DTOs, configuration and UI markup.
- **Flaky policy:** at most one retry, browser tests only, always reported. Quarantine the same day with an owner and issue; fix or delete within one week; no more than five quarantined. Never quarantine security tests without a replacement.
- **Prevent flakiness:** inject `Clock`, poll for conditions instead of sleeping, isolate data per test, and block outbound network in unit tests.
- **Budget:** aim for inner-loop tests in seconds and PR checks under about 10 minutes. If exceeded, move the slowest checks to nightly before adding hardware.

**Team working agreement (2-3 people)**
1. Every behaviour change arrives with a test that would fail without it. The reviewer checks this first.
2. Every bug fix starts with a failing test.
3. Mock only boundaries you own (LLM client, video search, email). Do not mock MongoDB queries.
4. Refactoring gets its own commit.
5. A red main branch is fixed or reverted before other work.

**Adoption order**
1. Boot 3.5.16; make deployment depend on CI.
2. Vitest, Testing Library and MSW for sign-in, course generation and progress pages.
3. Testcontainers and ArchUnit.
4. Typed DTOs, then OpenAPI with generated types, plus shared examples for Java and Python.
5. LLM/video interfaces with fakes, then the 20-case evaluation set.
6. Playwright journeys.
7. Changed-line coverage, then weekly mutation testing.

### Gaps
- No evidence was found on the best coverage or mutation threshold for small teams.
- Google's practices come from a very large codebase; transfer to a small team is an assumption.
- No timing was measured for the project's suites, so the 10-minute budget is a target only.
