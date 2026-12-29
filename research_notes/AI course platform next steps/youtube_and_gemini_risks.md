# YouTube and Gemini: legal, reliability and cost risks (checked 29 December 2026)

**Read this first: how the Google sources were read.** This session's network blocks `developers.google.com`, `ai.google.dev`, `aistudio.google.com` and `youtube.com`. Google pages were therefore read through domain-restricted web search, which returns extracts and paraphrases, not the full page. Wording in quotation marks below was returned as quoted text by that search and was not checked against the live page. Items marked **[extract]** rest on this. GitHub pages and files marked **[read]** were opened directly. Before launch, a person should open the linked terms and confirm the wording. These notes report what texts say; they are not legal advice.

## 1. What do YouTube's terms and API policies say?

### Takeaway
Both the YouTube Terms and the API Developer Policies prohibit scraping without permission, and the app's yt-dlp search is automated access outside the official API. The official API plus the standard embedded player is the route the texts describe. That route comes with a 30-day limit on stored metadata and limits on monetising playback.

### Cited Findings
**Automated access**
- YouTube's Terms ban accessing the service by automated means "such as robots, botnets or scrapers". The exceptions are public search engines following robots.txt, or YouTube's prior written permission. **[extract]** — [YouTube Terms](https://www.youtube.com/static?template=terms)
- The UK version also allows automated access as permitted by applicable law, so the text varies by country. **[extract]** — [YouTube Terms, GB](https://www.youtube.com/static?gl=GB&template=terms)
- The Developer Policies say API developers must not, and must not enable others to, "directly or indirectly, scrape YouTube Applications or Google Applications, or obtain scraped YouTube data or content". **[extract]** — [Developer Policies](https://developers.google.com/youtube/terms/developer-policies)

**Storing metadata**
- Data obtained without user authorisation may be stored only as long as needed, and "not longer than 30 calendar days". Clients must also check every 30 days that a video has not been deleted. **[extract]** — [Developer Policies, III.E.4](https://developers.google.com/youtube/terms/developer-policies)
- A June 2026 amendment lets approved, audited analytics developers keep some statistics for up to 36 months. Titles, creator names and descriptions stay under the 30-day refresh-or-delete rule. **[extract]** — [Derived metrics policy](https://developers.google.com/youtube/terms/derived-metrics-policy); [Terms revision history](https://developers.google.com/youtube/terms/revision-history)
- Developers must not download, cache or store copies of YouTube audiovisual content without prior written approval. **[extract]** — [Developer Policies](https://developers.google.com/youtube/terms/developer-policies)

**Embedding**
- The Terms permit showing videos through the embeddable YouTube player, and limit viewing to personal, non-commercial use. **[extract]** — [YouTube Terms](https://www.youtube.com/static?template=terms)
- The player viewport must be at least 200 x 200 px. Nothing may be placed over or obscure any part of the player; consent and basic playback controls are the stated exception. No more than one player may autoplay at once, and only when over half of it is visible. **[extract]** — [Required Minimum Functionality](https://developers.google.com/youtube/terms/required-minimum-functionality)
- Embeds must identify the site through the HTTP Referer header. A missing one produces player error 153, added July 2025. YouTube recommends the `strict-origin-when-cross-origin` policy. **[extract]** — [Required Minimum Functionality](https://developers.google.com/youtube/terms/required-minimum-functionality); [IFrame API revision history](https://developers.google.com/youtube/iframe_api_revision_history)

**Commercial use** (all **[extract]**, from the [Developer Policies](https://developers.google.com/youtube/terms/developer-policies))
- Selling an API client, and ad-supported clients, are listed as permitted commercial uses, subject to the other terms.
- Clients must not charge users to watch content in an embedded player, or gate a video behind any action other than clicking play.
- Ads on or inside the player need written approval. Ads elsewhere on a page with API data are allowed only if other content on that page has enough independent value on its own.
- Clients must not replicate YouTube's core experience unless they add significant independent value.

### Inferences
- A paid tier that charges for generation tools, notes or quizzes looks different under this text from one that locks videos behind payment. A login or paywall in front of the embedded lesson needs specific review because of the "gate access" wording.
- Saved courses that keep titles, channel names or view counts beyond 30 days conflict with the storage text if the data came from the API. Mitigation: keep the video ID and the app's own content (topic, order, segment, reasoning), add a `metadata_fetched_at` field, and run a refresh job at under 30 days that also removes deleted videos.
- Mixing yt-dlp with the official API raises the stakes: the scraping clause binds API developers, so the app's API access could be at risk too.

### Gaps
- Effective dates and exact section wording could not be checked on the live pages.
- Whether storing a bare video ID indefinitely is allowed, and the exact privacy-policy and branding requirements, were not confirmed.
- No text was found applying the commercial-use wording to paid course platforms specifically.

## 2. YouTube Data API quota and capacity

### Takeaway
Since 1 June 2026, `search.list` has its own bucket of 100 calls per day per project. At one search per topic, that is only 6, 4 or 2 full courses per day at 15, 25 or 50 topics. Caching or an approved extension is essential.

### Cited Findings
- The default allocation is 100 `search.list` calls, 100 `videos.insert` calls, and 10,000 units combined for all other endpoints, per day. **[extract]** — [Quota and Compliance Audits](https://developers.google.com/youtube/data/guides/quota_and_compliance_audits)
- The change is dated 1 June 2026. Each granular call costs 1 unit in its own bucket. **[extract]** — [Revision history](https://developers.google.com/youtube/v3/revision_history); [Quota calculator](https://developers.google.com/youtube/data/determine_quota_cost)
- **Conflict with older material:** articles and code saying "search costs 100 units out of 10,000" describe the old scheme. A third party confirms search no longer draws on the shared pool. — [Blotato](https://www.blotato.com/blog/youtube-api-pricing)
- The separate 4 December 2025 change cut upload cost from about 1,600 to about 100 units. It does not affect this app. **[extract]** — [Revision history](https://developers.google.com/youtube/v3/revision_history)
- More quota requires a compliance audit through the Audit and Quota Extension Form. `search.list` must be requested separately, with a detailed justification. **[extract]** — [Quota and Compliance Audits](https://developers.google.com/youtube/data/guides/quota_and_compliance_audits)
- One applicant reported a five-month delay (anecdotal, one post). — [YouTube Community](https://support.google.com/youtube/thread/381391908/youtube-api-quota-increase-delay-of-5-months?hl=en)

### Inferences
Arithmetic: courses per day = 100 / (topics x (1 - cache hit rate)), rounded down.

| Share of topic searches served from cache | 15 topics | 25 topics | 50 topics |
|---|---|---|---|
| 0% | 6 | 4 | 2 |
| 50% | 13 | 8 | 4 |
| 80% | 33 | 20 | 10 |
| 90% | 66 | 40 | 20 |

- The hit rates are illustrative, not measured. Popular beginner subjects should repeat most; niche subjects least.
- Retries and paginated searches consume the same 100 calls.
- `videos.list` is not the bottleneck. At 1 unit per call from the 10,000-unit pool, one detail call per topic allows 10,000 topics a day.
- Cache by normalised (subject, topic, level, language), expire at under 30 days, and share across users. Whole-course reuse saves the most.
- An unused hybrid fetcher in the code already calls the official API, but it counts search as 100 units and stops at 9,000. It needs updating to the separate bucket. Its fallback to yt-dlp should be removed if the API route is adopted.

### Gaps
- The per-call cost of 1 unit and the 50-ID batch limit for `videos.list` are long-standing behaviour but were not re-confirmed in the extracts. Check them before relying on batched refresh.
- No official figure was found for audit turnaround.

## 3. How reliable is yt-dlp from cloud IPs, and what else is there?

### Takeaway
Expect yt-dlp to fail unpredictably from cloud hosting. Its own contributors say YouTube heavily restricts server IPs and that this cannot be fixed in yt-dlp. It should not be a production dependency.

### Cited Findings
- 23 Dec 2026, yt-dlp contributor: "Server/VPN IPs are highly restricted by Youtube. You will have to have a way to get not-server IPs." The issue covers the "Sign in to confirm you're not a bot" error. **[read]** — [Issue 18300](https://github.com/yt-dlp/yt-dlp/issues/18300)
- 25-26 Feb 2025, contributor: "Youtube blocked anonymous access from many datacenter IPs", and "IP blocks are nothing that can be affected from the yt-dlp side." 12 Feb 2026, maintainer: "YT does not trust your IP address enough to allow anonymous access." **[read]** — [Issue 12475](https://github.com/yt-dlp/yt-dlp/issues/12475)
- The main bot-check issue opened June 2024, and new reports were still being marked as duplicates on 23 Dec 2026. **[read]** — [Issue 10128](https://github.com/yt-dlp/yt-dlp/issues/10128)
- Home connections are affected too: December 2026 reporters describe random failures and blocks of about 24 hours. **[read]** — [Issue 18300](https://github.com/yt-dlp/yt-dlp/issues/18300)
- An August 2026 report shows HTTP 429 followed by the bot check. **[read]** — [Issue 17406](https://github.com/yt-dlp/yt-dlp/issues/17406)
- The project wiki warns that using an account risks a temporary or permanent ban, that cookies rotate often, and that guest sessions are limited to about 300 videos or 1,000 requests per hour. The page was last edited June 2025, so the rates may be stale. **[read]** — [yt-dlp wiki](https://github.com/yt-dlp/yt-dlp/wiki/Extractors)
- yt-dlp now also needs a JavaScript runtime such as Deno for its YouTube support component, which adds deployment work. **[read]** — [yt-dlp README](https://github.com/yt-dlp/yt-dlp)

**Alternatives**
- Khan Academy no longer has a public API. — [Khan Academy support](https://support.khanacademy.org/hc/fr/community/posts/360073275571/comments/38456925391373)
- MIT OpenCourseWare is licensed CC BY-NC-SA 4.0. Its guidance says a business may not offer fee-paying, for-profit courses based on the material. Some items are excluded as "all rights reserved". — [MIT OCW terms](https://ocw.mit.edu/terms); [MIT non-commercial guidance](https://support.learn.mit.edu/hc/en-us/articles/42909296669339-How-does-MIT-define-non-commercial-use)

### Inferences
- Most reports concern video pages or downloads. The app's first-choice fetcher does a "flat" search only, which makes fewer requests and may be blocked less often. No source measured this, so it is not a basis for relying on it.
- Proxies, cookies and token plugins are common suggestions. They add cost and account risk, and they work around the restrictions described in section 1. They are not recommended.
- Practical mitigation order: official API search; shared cache; a hand-picked catalogue of trusted channels and playlists for common subjects, which avoids search calls; then a clear "no video found" state per topic. A catalogue is the best fallback found.

### Gaps
- No controlled 2026 measurement of yt-dlp search success rates by cloud provider was found.
- Internet Archive, Vimeo and PeerTube search APIs were not verified. Treat them as leads only.

## 4. Gemini models, prices, free tier and data use

### Takeaway
For December 2026 the practical choices are `gemini-3.5-flash-lite` (cheapest: $0.30 in / $2.50 out per million tokens) and `gemini-helium` (Google's default general model: $1.50 / $7.50). The app's `gemini-flash-latest` alias has already moved several times and once raised a user's bill sharply. Pin a named model instead.

### Cited Findings
**Prices per million tokens, paid tier, as indexed December 2026**

| Model | Input | Output, including thinking | Notes |
|---|---|---|---|
| `gemini-helium` | $1.50 | $7.50 | Generally available 18 Dec 2026; free tier exists; thinking defaults to high — [model page](https://aistudio.google.com/docs/models/gemini-helium), [release notes](https://aistudio.google.com/docs/changelog) |
| `gemini-3.8-flash` | $0.75, then $1.50 | $3.75, then $7.50 | Introductory price ends 31 Dec 2026 and doubles 1 Jan 2027; thinking defaults to medium — [What's new in 3.8](https://ai.google.dev/gemini-api/docs/whats-new-gemini-3.8) |
| `gemini-3.5-flash-lite` | $0.30 | $2.50 | Described as fastest and lowest-cost for high volume; free tier exists — [Choosing a model](https://aistudio.google.com/docs/choosing-a-model) |
| `gemini-3.1-flash-lite` | $0.25 | $1.50 | Google's migration table points to 3.5 Flash-Lite — [pricing](https://ai.google.dev/gemini-api/docs/pricing), [latest models](https://aistudio.google.com/docs/latest-model) |

All **[extract]**. An independent price file matches the first three rows and lists a 7 May 2027 retirement date for 3.1 Flash-Lite **[read]** — [LiteLLM price file](https://raw.githubusercontent.com/BerriAI/litellm/main/model_prices_and_context_window.json).

- **Conflict:** one search extract gave Helium as $0.30 / $2.50 with minimal thinking, citing the [latest models page](https://aistudio.google.com/docs/latest-model). The model page, the choosing-a-model page and LiteLLM all give $1.50 / $7.50. The lower figure equals the Flash-Lite price and is probably a mix-up.
- Google's migration table points 3.8, 3.6 and 3 Flash users to Helium. **[extract]** — [Latest models](https://aistudio.google.com/docs/latest-model)
- Since 1 Dec 2026, `gemini-2.5-flash` calls are routed to `gemini-3.5-flash-lite` and billed at its rates. **[extract]** — [Deprecations](https://ai.google.dev/gemini-api/docs/deprecations)

**The `gemini-flash-latest` alias**
- Google's docs say a "latest" alias points to the newest release of a variation, which may be stable, preview or experimental. They promise two weeks' email notice before it changes. **[extract]** — [Models](https://ai.google.dev/gemini-api/docs/models)
- Its documented targets were 3 Flash Preview (21 Jan 2026) and 3.5 Flash (19 May 2026). **[extract]** — [Release notes](https://ai.google.dev/gemini-api/docs/changelog)
- A user reports it moved to 3.6 Flash around 21 July 2026, and that about 47,800 short calls then cost about $220-250. A Google moderator called the change intended. — [Developer forum](https://discuss.ai.google.dev/t/prepaid-credits-depleted-10x-faster-than-expected-gemini-flash-latest-silently-repointed-to-3-6-flash-with-thinking-on-default-requesting-goodwill-adjustment-govde-koseli-parantezi-doldurun/176472)
- **Current target unconfirmed.** LiteLLM prices the alias at $0.75 / $3.75, which matches 3.6, 3.7 and 3.8 Flash. No official entry naming today's target was found. **[read]** — [LiteLLM](https://raw.githubusercontent.com/BerriAI/litellm/main/model_prices_and_context_window.json)

**Free tier**
- Third-party reports agree on about 5 requests per minute and 20 per day for 3.8 Flash, and about 15 per minute and 500 per day for 3.5 Flash-Lite. Google reportedly no longer publishes these numbers. — [aiplug.work](https://aiplug.work/en/blog/gemini-free-tier-limits); [activepieces](https://www.activepieces.com/blog/gemini-api-rate-limits-for-every-tier-in-2026)
- Monthly spend caps by tier: $250 (Tier 1), $2,000 (Tier 2), $20,000-100,000 (Tier 3). Lower caps can be set per project. **[extract]** — [Billing](https://ai.google.dev/gemini-api/docs/billing)

**Data use, regions and age** (all **[extract]**, from the [Gemini API Additional Terms](https://ai.google.dev/gemini-api/terms); indexed copy about eight months old)
- On unpaid services, human reviewers may read and process inputs and outputs to improve products. Google says not to submit sensitive, confidential or personal information. On paid services, prompts and responses are not used to improve products.
- "You may use only Paid Services when making API Clients available to users in the European Economic Area, Switzerland, or the United Kingdom."
- The services may not be used in an app "directed towards or is likely to be accessed by individuals under the age of 18". This wording also appears in the [March 2024 archive](https://ai.google.dev/gemini-api/terms-archive/terms_03_20_24).

### Inferences
- **The under-18 clause may be the largest single issue for an education product.** School and teen learners are an obvious audience. An 18+ sign-up rule and adult positioning is the minimum response; otherwise ask Google in writing or use a provider whose terms allow minors.
- The code comment says the alias stops model retirements breaking generation. That is true, but it trades a visible failure for silent changes in price and behaviour. Pin the model in configuration, log the model version returned, and watch the deprecations page.
- The free tier suits development only. Flash at 20 a day covers one 15-topic course (16 calls) and cannot complete a 25-topic course.

### Gaps
- The often-cited sentence that most production apps should use a specific stable model was not found in the extracts, so it is not attributed to Google here.
- Free-tier limits for Helium were not found. The project's own AI Studio rate-limit page is the authority.

## 5. What does one course cost, and what would reduce it?

### Takeaway
On the stated assumptions a 25-topic course costs about $0.02 on 3.5 Flash-Lite or $0.10 on Helium. Hidden thinking tokens can triple that or more. Model cost is small; YouTube search quota is the tighter limit.

### Cited Findings
- Thinking tokens are billed as output. **[extract]** — [Gemini 3.8 Flash page](https://ai.google.dev/gemini-api/docs/models/gemini-3.8-flash)
- 3.8 Flash supports only low, medium and high thinking; users report thousands of thinking tokens on simple requests. — [What's new in 3.8](https://ai.google.dev/gemini-api/docs/whats-new-gemini-3.8); [forum](https://discuss.ai.google.dev/t/please-add-a-none-thinking-level-for-gemini-models/200758)
- Helium supports structured outputs, and its thinking can be set to minimal. **[extract]** — [Helium page](https://aistudio.google.com/docs/models/gemini-helium)
- Batch prices are half the standard rate for 3.5 Flash-Lite, 3.8 Flash and Helium. **[read]** — [LiteLLM](https://raw.githubusercontent.com/BerriAI/litellm/main/model_prices_and_context_window.json)
- Grounding with Google Search: 5,000 free searches a month shared across Gemini 3 and newer, then $14 per 1,000. Each search the model runs is billed. **[extract]** — [Grounding docs](https://aistudio.google.com/docs/google-search)
- Video understanding accepts public YouTube URLs only. It is in preview at no charge, with pricing "likely to change"; the free tier allows 8 hours of YouTube video a day, and a request can hold 10 videos. **[extract]** — [Video understanding](https://ai.google.dev/gemini-api/docs/video-understanding)
- Video uses roughly 100 tokens per second at low resolution and 300 at high. Google's pages disagree on exact figures. **[extract]** — [Token docs](https://aistudio.google.com/docs/tokens); [Media resolution](https://ai.google.dev/gemini-api/docs/media-resolution)
- A forum report says clipping a YouTube URL no longer trims audio, raising token use about 20 times on long videos. — [Forum](https://discuss.ai.google.dev/t/videometadata-clipping-on-youtube-urls-no-longer-clips-audio-frames-still-clipped-20x-token-inflation-on-long-videos/178970)

### Inferences
Formula: (topics + 1 planning call) x (1,500 x input price + 200 x output price) / 1,000,000. One call costs $0.00095 on 3.5 Flash-Lite, and $0.00375 on Helium or on 3.8 Flash from January 2027.

| Model and thinking | 15 topics (16 calls) | 25 topics (26 calls) | 50 topics (51 calls) |
|---|---|---|---|
| 3.5 Flash-Lite, none | $0.015 | $0.025 | $0.048 |
| 3.5 Flash-Lite, +1,000 thinking tokens per call | $0.055 | $0.090 | $0.176 |
| 3.8 Flash to 31 Dec 2026, none | $0.030 | $0.049 | $0.096 |
| Helium, or 3.8 Flash from 1 Jan 2027, none | $0.060 | $0.098 | $0.191 |
| Same, +1,000 thinking tokens per call | $0.180 | $0.293 | $0.574 |

- The 1,000 thinking tokens are an assumption for sensitivity, not a measurement. The planning call will also exceed 200 output tokens on long courses, but it is one call.
- **1,000 courses of 25 topics:** about $25 on Flash-Lite, or $98 to $293 on Helium.
- **Structured output:** worth adopting. It reduces broken JSON and retries; the app currently asks for JSON in the prompt and parses text. It does not make the facts correct, so still check that the chosen video is in the candidate list and that times fit its length.
- **Batching topics into one call:** saves requests more than money. Assuming 300 shared instruction tokens and 1,200 tokens of candidates per topic, 25 topics in one call cost $0.0216 on Flash-Lite against $0.0238 separately, about 9% less, but use 1 request instead of 25. Batches of about five limit the damage from one bad answer.
- **Batch API:** halves the price but is asynchronous, so it fits pre-building popular courses, not a waiting user.
- **Grounding:** poor value for picking videos. One search per topic is $0.35 per 25-topic course after the free allowance, more than the model itself, and it does not replace YouTube search.
- **Video understanding:** the feature that could support real start and end times. A 10-minute video at 100 tokens per second is 60,000 tokens: $0.018 on Flash-Lite or $0.09 on Helium. For 25 topics, one chosen video each, that is $0.45 or $2.25 if charged at normal input rates. Use it only on the final choice, cache the result, and treat it as optional while in preview.
- **Current start and end times are weakly grounded.** The first-choice fetcher returns no subtitles, yet the prompt asks Gemini to judge videos by subtitles and return times. Until there is evidence for a segment, play the whole video or use chapter timestamps from the description.

### Gaps
- Real token counts were not measured. Log `usage_metadata` for about 20 courses to replace the assumptions.
- It is unclear which terms govern sending YouTube URLs to Gemini in a commercial app. A developer asked and no official answer was found — [Forum](https://discuss.ai.google.dev/t/terms-for-passing-public-youtube-urls-to-gemini-api-in-a-commercial-app-which-document-governs-this/189597).

## 6. What do Google's terms say about rotating API keys?

### Takeaway
Gemini limits apply per project, not per key, so rotating keys from one project gains nothing. Using keys from several projects to exceed the limits runs into Google's general wording against circumventing documented limits.

### Cited Findings
- "Rate limits are applied per project, not per API key." Daily limits reset at midnight Pacific. **[extract]** — [Rate limits](https://ai.google.dev/gemini-api/docs/rate-limits)
- Under the Google APIs Terms, Google sets limits at its discretion, developers agree not to attempt to circumvent documented limits, and going beyond them needs Google's express consent. Access can be suspended without notice. **[extract]** — [Google APIs Terms](https://developers.google.com/terms?hl=en)
- The search found no clause in the Gemini-specific terms about circumventing rate limits. Google's abuse page lists reduced limits, suspension and account closure as responses to policy violations. **[extract]** — [Gemini terms](https://ai.google.dev/gemini-api/terms); [Abuse monitoring](https://ai.google.dev/gemini-api/docs/usage-policies)
- YouTube's policy is explicit: creating multiple projects to gain quota is "sharding" and prohibited. Separate projects for distinct uses, such as development and production, are fine. Penalties include reduced quota, revoked keys or account termination. **[extract]** — [Developer Policies guide](https://developers.google.com/youtube/terms/developer-policies-guide); [YouTube API Terms](https://developers.google.com/youtube/terms/api-services-terms-of-service)

### Inferences
- The code tries up to five keys and moves on after *any* error, not only a limit. Bad requests and outages are therefore repeated up to five times, adding delay and possibly cost, with no waiting between tries.
- Mitigation: one paid project per environment and one key; exponential backoff with jitter on 429 and 503; no retry on 400 or 403; a job queue with a concurrency cap; a project spend cap; and a paid tier upgrade when limits bind. A second key is legitimate for replacing a leaked or expiring key, not for capacity.
- Do not copy the key-rotation pattern to the YouTube API.

### Gaps
- It is not known whether the app's five keys belong to one project or several. The owner should check, because it decides whether rotation is merely useless or a terms concern.
- No Google statement was found that specifically addresses rotating Gemini keys across projects.

### Risk register and recommended order

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| yt-dlp blocked in production | High | No courses generated | Official API, cache, trusted-channel catalogue |
| yt-dlp use conflicts with YouTube wording | High (text is direct) | Loss of access, takedown | Remove yt-dlp from production |
| Search quota runs out (100 a day) | High on launch | 2-6 courses a day | Cache, course reuse, apply for an extension early |
| Under-18 users on Gemini | Depends on audience | Loss of API access | 18+ rule, written answer from Google, or another provider |
| Free tier used with EEA, Swiss or UK users | Medium | Terms breach, weaker privacy | Paid billing before launch |
| Alias changes price or behaviour | High (has happened) | Surprise bills | Pin model, set thinking level, spend cap |
| Stored metadata older than 30 days | High without a job | API policy breach | Refresh or delete job |
| Invented start and end times | High | Poor lessons | Whole video, chapters, or video understanding |
| Multi-project key rotation | Unknown | Suspension | One project, backoff, paid tier |

Likelihood and impact are the researcher's judgement from the evidence above, not published ratings.
