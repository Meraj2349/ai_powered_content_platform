# Secure video supply before adding quizzes

The next phase should make course generation dependable and permitted first, then add learning features. Today the app finds videos with yt-dlp, whose contributors say YouTube heavily restricts server addresses, and YouTube's published terms restrict automated access without permission. The official search route appears to allow only 100 searches a day, or **about 6, 4 or 2 full-length courses at the app's 15-, 25- and 50-topic maximums**. That scarcity sets the architecture: jobs must survive restarts, never repeat finished searches, and share results between users. We recommend making Spring Boot the only service that writes to MongoDB, turning the Python service into a stateless worker, and building a small job queue in the existing database. Among learning features, quizzes have the strongest evidence but need a permitted source for what a video says, and **that question is unresolved**. Dead-video checks, video swapping and plan checks can go ahead without it. Gemini is cheap by comparison, at roughly $0.02 to $0.30 for a 25-topic course under stated assumptions, but its reported ban on apps likely to be used by under-18s could decide who the product can serve.

**How far to trust this report.** Research was done on 29 December 2026 from a network that blocked many sites. Each source is marked **[read]** if the page or its official source file was opened, or **[extract]** if only a search result's excerpt was seen. Every product, academic, Google and YouTube policy source is an extract. **Confirm Google and YouTube terms, quotas and prices on the live pages before acting.** This report describes what those texts appear to say and gives no legal conclusions. Statements marked **[code]** come from reading this repository; no tests or load measurements were run. Unmarked recommendations are our judgement.

## Generating a course from a topic no longer sets a product apart

LearnPath is the closest match found. It builds levelled paths from YouTube videos and adds transcript-based exercises and spaced review ([LearnPath features](https://learnwithpath.com/features) [extract]). It also replaces unavailable videos while keeping the learner's progress ([LearnPath FAQ](https://learnwithpath.com/faq) [extract]). These are the company's own claims; no independent review was found.

| Product | What it offers beyond "topic in, course out" | Reported price (all [extract]) |
|---|---|---|
| LearnPath | Quizzes, spaced review, video replacement, cloning, certificates | Two free paths; Pro $12.99 a month, or $8.99 billed annually ([pricing](https://learnwithpath.com/pricing)) |
| roadmap.sh | AI courses, roadmaps, quizzes and chat | Small one-time free allowance; $10 a month ([Premium](https://roadmap.sh/premium)) |
| Oboe | Generated text courses with quizzes | Free creation; $15 and $40 a month in December 2025 ([TechCrunch](https://techcrunch.com/2025/12/10/oboe-raises-16-million-from-a16z-for-its-ai-powered-course-generation-platform/)) |
| YouTube Courses | Progress tracking, badges and creator quizzes | Part of YouTube ([YouTube Help](https://support.google.com/youtube/answer/12751869?hl=en)) |

Because Oboe gives course creation away and YouTube adds learning tools to videos it already hosts, charging for generation alone looks weak. Your remaining ground is **choosing the best human-made video across many creators, explaining the choice, and letting learners review and improve courses**. That also answers a recurring complaint about AI courses: one Oboe tester found the content thin, though without catching errors ([AI Goes to College](https://aigoestocollege.substack.com/p/oboecom-ai-fueled-self-directed-learning) [extract]). Curation does not remove every AI risk. A 2026 preprint on AI-planned learning paths reports invented content and topics placed before their prerequisites ([PersonaPath](https://arxiv.org/html/2609.18861) [extract]).

### Quizzes have the best evidence and an unmet dependency

In a trial with 703 students, short quizzes inside an online lecture improved performance on its final segment compared with review slides ([Communications Psychology](https://www.nature.com/articles/s44271-025-00234-5) [extract]). A review of 29 studies found that spacing out self-testing beat cramming it, with an effect size of 0.74, which is large for education research ([Latimier et al.](https://link.springer.com/10.1007/s10648-020-09572-8) [extract]). This supports better learning, not better user retention. No study was found of AI-written quizzes on curated YouTube paths.

**Our research notes conflict here, and we resolve it as follows.** The product notes rank quizzes first; the risk notes show no confirmed way to obtain transcripts. The app does not have them today: its default search sends Gemini a note saying subtitles are available but extraction is disabled, then asks it to judge videos by their subtitles [code]. So **quizzes move behind a decision gate, and spaced review moves with them**, because it reuses missed quiz questions.

Three possible routes are worth checking. The first is written permission or creator-supplied transcripts. The second is Gemini's video understanding, which accepts public YouTube links but is in preview with pricing "likely to change" ([Gemini docs](https://ai.google.dev/gemini-api/docs/video-understanding) [extract]). A developer asked Google which terms govern that use in a commercial app, and no official answer was found ([forum thread](https://discuss.ai.google.dev/t/terms-for-passing-public-youtube-urls-to-gemini-api-in-a-commercial-app-which-document-governs-this/189597) [extract]). The third is human-written questions based on the topic rather than the video. They avoid the transcript question, but the trial above did not test that format.

### Four features can proceed without transcripts

| Feature | Why it earns a place | First version |
|---|---|---|
| Dead-video check | Competitors plan for video loss; YouTube reportedly requires a periodic check (next section) | Scheduled check by video ID; flag the topic; keep progress |
| Swap a video | Addresses both weak choices and lost videos | Pick from stored runner-up IDs, or paste a link |
| Plan check and "why this video" | Prerequisite mistakes are documented; the app already asks Gemini for a reason and hides it in the topic description [code] | Check order and duplicates; show the reason in its own field |
| Clone a public course | Competitor signal only, but cheap and uses no search quota | Copy the plan; reset progress |

Defer certificates, streaks, notes and reminders, because no strong evidence was found that they improve learning in this kind of product. If quizzes go ahead, **do not lock the next video behind a passing score**. No evidence was found that locking helps, and YouTube's policy wording discourages gating videos behind other actions.

## YouTube search capacity is the tightest limit, ahead of AI cost

### The current video source is the largest risk

YouTube's Terms, as extracted, bar access by automated means "such as robots, botnets or scrapers", except for public search engines or with prior written permission ([YouTube Terms](https://www.youtube.com/static?template=terms) [extract]). Its Developer Policies separately tell API users not to scrape or obtain scraped YouTube data ([Developer Policies](https://developers.google.com/youtube/terms/developer-policies) [extract]). Whether and how this applies to your use needs a person to read the live text and, if the product is commercial, qualified advice.

The reliability problem stands on its own. On 23 December 2026 a yt-dlp contributor wrote that "Server/VPN IPs are highly restricted by Youtube" ([issue 18300](https://github.com/yt-dlp/yt-dlp/issues/18300) [read]). An earlier comment says such blocks cannot be affected from yt-dlp's side ([issue 12475](https://github.com/yt-dlp/yt-dlp/issues/12475) [read]). The strongest counter-argument is that this app only searches and does not download, which may trigger fewer blocks. Nobody has measured that, so it is not a basis for a launch. **Plan to remove yt-dlp from production**, and do not add proxies or account cookies to keep it working.

### The official route works only with reuse

Since 1 June 2026, search reportedly has its own allowance of **100 calls per project per day** ([quota guide](https://developers.google.com/youtube/data/guides/quota_and_compliance_audits), [revision history](https://developers.google.com/youtube/v3/revision_history) [extract]). Older articles describing 100 units per search from a 10,000-unit pool are out of date, and so is the app's unused API fetcher, which still counts that way [code]. The table assumes one search per topic. The reuse rates are illustrations, not forecasts.

| Topic searches answered from cache | 15 topics | 25 topics | 50 topics |
|---|---|---|---|
| None | 6 courses a day | 4 | 2 |
| Half | 13 | 8 | 4 |
| 80% | 33 | 20 | 10 |

Four measures follow. Offer an existing matching course before generating a new one. Cache search results across users. Keep a hand-picked list of trusted channels for common subjects. Cap generations per user, because the only limit found in the code is a general request limit per network address [code]. **Apply for more quota early**: it needs a compliance audit and a separate justification for search, and one applicant reported a five-month wait ([community post](https://support.google.com/youtube/thread/381391908/youtube-api-quota-increase-delay-of-5-months?hl=en) [extract]). Do not create extra projects for capacity; YouTube's guide calls that "sharding" and prohibits it ([policies guide](https://developers.google.com/youtube/terms/developer-policies-guide) [extract]).

### One refresh job can serve two needs

The Developer Policies reportedly limit storage of API data fetched without user authorisation to 30 calendar days and require checks for deleted videos ([Developer Policies](https://developers.google.com/youtube/terms/developer-policies) [extract]). The app stores video titles indefinitely [code]. A single job that refreshes or removes metadata before day 30 and flags missing videos covers both this rule and the dead-video feature. Runner-up videos should be stored as IDs plus your own reasoning, with titles refreshed on the same schedule. Whether bare IDs may be kept indefinitely was not confirmed.

The same policies reportedly bar charging users to watch embedded videos or gating a video behind any action other than clicking play. Selling generation tools reads differently from selling access to lessons. Courses in this app currently sit behind a login [code], so add "does a login count as a gate?" to the questions for review.

### Gemini is affordable, but audience and model choice matter

Gemini's terms, in an indexed copy about eight months old, say the services may not be used in an app "directed towards or is likely to be accessed by individuals under the age of 18" ([Gemini API terms](https://ai.google.dev/gemini-api/terms) [extract]). **For an education product, this may be the most important sentence in this report.** Decide the audience before building anything aimed at schools. The same terms say only paid services may be used for apps offered in the EEA, Switzerland or the UK, and that human reviewers may read free-tier inputs. Use the paid tier before launch and send no personal data in prompts.

| Model (reported December 2026 price per million tokens) | 25 topics, no thinking | With 1,000 thinking tokens per call |
|---|---|---|
| 3.5 Flash-Lite: $0.30 in, $2.50 out ([Google](https://aistudio.google.com/docs/choosing-a-model) [extract]) | $0.025 | $0.090 |
| Helium: $1.50 in, $7.50 out ([Google](https://aistudio.google.com/docs/models/gemini-helium) [extract]) | $0.098 | $0.293 |

These are our calculations: 26 calls at 1,500 input and 200 output tokens each. An independent price file agrees with both rates ([LiteLLM](https://raw.githubusercontent.com/BerriAI/litellm/main/model_prices_and_context_window.json) [read]), although one conflicting extract showed Helium at the Flash-Lite price. Log real token use for about 20 courses to replace the assumptions.

The app uses the moving name `gemini-flash-latest` [code]. A user reported that this name silently moved to a dearer model, after which about 47,800 short calls cost some $220 to $250 ([developer forum](https://discuss.ai.google.dev/t/prepaid-credits-depleted-10x-faster-than-expected-gemini-flash-latest-silently-repointed-to-3-6-flash-with-thinking-on-default-requesting-goodwill-adjustment-govde-koseli-parantezi-doldurun/176472) [extract]). Pin a named model, set its thinking level and set a spend cap. Choose between the two with the evaluation set described below, starting from the cheaper one.

Two code habits also need to change. The client tries up to five keys after any error [code], yet Google applies limits per project, not per key ([rate limits](https://ai.google.dev/gemini-api/docs/rate-limits) [extract]). Use one key per environment, wait and retry on overload, and do not retry bad requests. The app also asks Gemini for start and end times without showing it the spoken content. Play whole videos, or use chapter times from the description, until there is evidence for a segment.

## Give Spring sole ownership of data and make jobs restartable

### The shared database is fine; two writers are the problem

Azure's guidance says two services should not share a data store ([Azure](https://learn.microsoft.com/en-us/azure/architecture/microservices/design/data-considerations) [extract]). AWS accepts a shared database conditionally but warns against tables that several services write to ([AWS](https://docs.aws.amazon.com/prescriptive-guidance/latest/modernization-data-persistence/shared-database.html) [read]). This project does the second. Python writes jobs, topics, courses, progress and user records, while Java writes several of the same collections, and enrolment logic exists in both [code]. Python also saves a course in several steps with no transaction, so a failure partway leaves loose records.

Keep one database and make Spring its only writer. Python then needs no database credentials, and validation lives in one place.

### A small MongoDB queue fits better than new infrastructure

FastAPI's documentation presents background tasks as suited to small jobs and suggests larger tools for heavy work ([FastAPI](https://github.com/fastapi/fastapi/blob/master/docs/en/docs/tutorial/background-tasks.md) [read]). The deploy scripts target Heroku [code], which restarts processes at least daily ([Heroku](https://devcenter.heroku.com/articles/dyno-restarts) [extract]). A course in progress is then lost. Worse, a retry repeats every search: **one interrupted 25-topic course can waste a quarter of the day's allowance**.

| Option | Survives restarts | Adds | Verdict for this phase |
|---|---|---|---|
| Current background tasks | No | Nothing | Replace |
| MongoDB queue owned by Spring | Yes | One module you must test carefully | **Choose this** |
| Celery, Dramatiq or RQ with Redis | Yes, if configured | Redis and a worker process | Reconsider with several job types |
| Temporal | Yes | A new programming model and service | Too much for one workflow |

The flow is simple. The web app asks Spring for a course and sends a unique request key, so a repeated click returns the same job. Spring saves the job and answers at once. The Python worker asks Spring for work and receives it with a time-limited claim, called a lease. It reports each topic as it finishes and renews the lease. If the worker dies, the lease expires and another run continues from the last saved topic. Every update must carry the current attempt number, so a slow old worker cannot overwrite a newer one. The internal endpoints must refuse to run without a shared secret; today that check is skipped if the secret is not set [code].

A MongoDB write to one document is all-or-nothing ([MongoDB](https://www.mongodb.com/docs/manual/core/write-operations-atomicity/) [extract]), which makes a safe claim possible. Transactions across documents need a replica set ([MongoDB](https://www.mongodb.com/docs/manual/core/transactions-production-consideration/) [extract]), which the project's local and test databases are not [code]. So derive record IDs from the job ID, save topics, then the course, then enrolment, and mark the job complete last. Repeating those steps is then harmless. An interrupted topic may still be searched and billed twice.

Keep polling for progress. Azure documents this accept-then-check pattern ([Azure](https://learn.microsoft.com/azure/architecture/patterns/async-request-reply) [extract]), and jobs lasting minutes gain little from live connections. Returning each finished topic will improve the wait more than faster updates.

### Two services are still right for now

Here the notes pull in opposite directions. The architecture notes say yt-dlp is the one solid reason to keep Python, while the risk notes say to remove yt-dlp. Once video search is an ordinary web API, a single Spring service becomes a reasonable design. **We would still keep Python for this phase**, because the generation code and tests already work there and a rewrite would not make jobs durable. Revisit the choice once Spring owns the jobs. Put generation behind narrow interfaces so either answer stays cheap.

For code structure, group by feature: identity, courses, generation and admin in Spring, with matching folders in React. Use replaceable interfaces only around slow outside systems: the AI model, video search and the job API. A tool such as ArchUnit can check these rules in ordinary Java tests ([ArchUnit](https://github.com/TNG/ArchUnit/blob/main/README.md) [read]). Record existing violations, block new ones, and avoid a large restructure.

### Spring Boot needs two separate upgrades

The project pins Spring Boot 3.5.0 [code]. Version 3.5.16 was the last open-source release of that line ([Spring blog](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/) [read]). Move to 3.5.16 now, as a small step. Then plan for **4.2, with open-source support listed until 31 December 2027**. Skip 4.0, whose support ends on 31 December 2026 ([endoflife.date](https://github.com/endoflife-date/endoflife.date/blob/master/products/spring-boot.md) [read]). The 4.x move renames starters, changes the JSON library and moves the MongoDB connection settings ([migration guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide) [read, through a summarising tool]). A missed setting could send the app to a default database, so test the connection explicitly. The 4.1 and 4.2 release notes still need review.

## Test-first work pays off through small steps

### What the evidence supports

Four Microsoft and IBM teams using test-driven development had 60% to 90% fewer pre-release defects than comparable projects, with managers estimating 15% to 35% more time ([Microsoft Research](https://www.microsoft.com/en-us/research/blog/exploding-software-engineering-myths/) [extract]; another summary gives [40% to 90%](https://www.infoq.com/news/2009/03/TDD-Improves-Quality) [extract]). Those teams were not randomly assigned. A family of 12 experiments found no relevant quality advantage over writing tests afterwards in small steps, though it used beginners and toy tasks ([Santos et al.](https://arxiv.org/pdf/2011.11942v1) [extract]). A study of 39 professionals linked better results mainly to short, steady cycles, not to writing the test first ([Fucci et al.](https://arxiv.org/abs/1611.05994v1) [extract]).

So adopt test-driven development for its rhythm and safety net, and don't promise a specific fall in bugs. Follow Kent Beck's loop: list the scenarios, write one failing test, make it pass, tidy up, repeat ([Canon TDD](https://newsletter.kentbeck.com/p/canon-tdd) [extract]). For each user story, start with one failing test at the API boundary and work inwards. Before changing untested code, write tests that record what it does now. Prompt experiments and visual styling can skip the loop if tests arrive before merging.

For the job queue, a good first test list is: two workers cannot claim the same job; an expired lease can be claimed again; an old attempt cannot save a result; a repeated topic result creates one record; a restart does not repeat finished topics; the last failed attempt marks the job failed; and a repeated request key returns the original job. **Use a real MongoDB and a controllable clock**, because all-or-nothing updates are the thing being tested.

### What each part should test

| Part | Every pull request | What exists today [code] |
|---|---|---|
| Spring | Fast unit tests for job, progress and permission rules; API tests against real MongoDB; architecture rules | One broad API integration test, worth keeping, plus a focused validation test |
| Python | Pipeline tests with a fake model and fake video search: broken JSON, invented links, empty replies, timeouts, quota errors | Generation tests that replace module functions |
| React | Page tests for loading, error, empty and success states with simulated network replies | None; only lint and build |
| Whole system | Three to five browser journeys with a fake AI provider | None |

For the frontend, use Vitest, Testing Library, Playwright and **MSW 2.15, not 3**: MSW 3 needs TypeScript 5.9 and the project uses 5.8 ([npm registry](https://registry.npmjs.org/msw/latest) [read]). In Java, Testcontainers can start MongoDB for each test run ([Spring docs](https://docs.spring.io/spring-boot/3.5/reference/testing/testcontainers.html) [read]), which removes the manual setup.

Test AI quality separately from code. Pull requests use fakes and never call Gemini. When a prompt or model changes, run a fixed set of realistic requests several times and compare with the last accepted result; Anthropic suggests that 20 to 50 tasks is a good start ([Anthropic](https://www.anthropic.com/research/demystifying-evals-for-ai-agents) [extract]). Score usable courses, topic order, video match, duplicates, time and cost. A correctly shaped reply can still be wrong, so always check that the chosen video was in the search results.

Agreement between services needs its own check. Most backend responses are untyped maps [code], so describe the **new generation endpoints** with typed classes first and convert the others as you touch them. Generate the frontend's types from the API description and fail the build if they differ. Keep shared example messages that both the Java and Python tests must accept. Pact, a dedicated contract tool, helps most when two actively developed services evolve separately ([Pact](https://docs.pact.io/getting_started/what_is_pact_good_for) [read]); it is unnecessary here for now.

In CI, block merges on tests, contract differences and architecture rules. Treat coverage as a way to find gaps, since research found only a low to moderate link between coverage and a test suite's ability to catch faults ([Inozemtseva and Holmes](https://cs.ubc.ca/~rtholmes/papers/icse_2014_inozemtseva.pdf) [extract]). Start by warning below about 80% on changed lines, a number that is our judgement. Fix one gap immediately: the Python deployment runs on a branch push without waiting for tests, and the Spring deployment is started by hand with no test check [code].

## Prioritised order of work: decisions, foundations, then features

Three questions cost little to ask and can change the plan. Start them on day one, because answers from Google may be slow.

| Decision | What it affects | If the answer is no or unclear |
|---|---|---|
| **A. Video source:** can the team use the official API within its terms, including storage and login? | Everything | Limit the product to a hand-picked catalogue whose use has been checked |
| **B. Audience:** will under-18s be likely users? | Gemini use, sign-up, marketing | If yes or unclear, get Google's written answer or assess another provider; an 18+ rule is a minimum step for an adult product, not proof of compliance |
| **C. Video content:** is there a permitted source for what a video says? | Quizzes, spaced review, exact segments | Leave these out; consider human-written topic questions |

The sizes below are relative judgements, not time estimates. Finish each step, with its tests, before starting the next.

| Order | Work | Size | Done when |
|---|---|---|---|
| 1 | **Safe baseline.** Spring Boot 3.5.16; deployments require passing tests; pin the Gemini model; one key; spend cap; stop asking for unsupported segment times. Submit the quota request once A is clear | Small | A failing test blocks deployment, and the model in use is recorded |
| 2 | **Safety net.** Tests recording today's generate-and-poll behaviour; first React page tests; interfaces with fakes for the model and video search | Medium | The whole generation flow runs in tests with no outside calls |
| 3 | **Official video search.** New adapter; correct quota count; per-user cap; clear "no video found" state; yt-dlp out of production | Medium | A course is generated using only the official API, and running out of quota gives a clear message |
| 4 | **Durable jobs.** Spring-owned queue, leases, saved topics, typed endpoints; database access removed from Python | Large | Killing the worker mid-course loses at most the topic in progress |
| 5 | **Reuse and refresh.** Shared search cache, course reuse, trusted-channel list, one refresh and dead-video job | Medium | No API metadata passes 30 days unrefreshed, and missing videos are flagged |
| 6 | **Curation features.** Swap a video, show the reason, check topic order; then cloning. Create the 20-case evaluation set with the topic check | Medium | Learners can replace a weak or missing video without losing progress |
| 7 | **Spring Boot 4.2**, once the test suite can protect it. Bring it forward if a serious unpatched 3.5 flaw appears | Medium | All tests pass and the database connection is verified |
| 8 | **Quizzes, then spaced review**, only if C is resolved | Medium each | Questions are traceable to a permitted source, can be reported, and never lock a video |

Steps 1 to 5 are the core of the phase. **If capacity runs short, stop after step 6 or bring the 4.2 upgrade forward; don't skip step 4 to reach quizzes sooner.** Steps 3 and 4 are in this order because a durable queue around a blocked video source still produces nothing. Until step 5 brings caching, treat the product as a small, capped beta.

Track searches per completed course, cache reuse, generation success, cost per course, share of courses with a missing video, and learners returning after four weeks. The first two show whether the product can grow; the last shows whether the learning features matter. Missing evidence to collect yourselves includes user demand, real token use, the rate of dead videos, and willingness to pay.

## Conclusion

The durable queue looks like engineering housekeeping, but under a limit of 100 searches a day it is a capacity feature. The refresh job looks like compliance work, but it also produces the dead-video feature that the closest competitor advertises. Building those two pieces well moves the product and its risk position forward together.

The larger shift is in what the team is making. If anyone can generate a course, the valuable asset is a growing library of well-chosen, checked and learner-corrected paths. Every reused course saves scarce searches and gains more feedback, so the quota limit and the product strategy point the same way.
