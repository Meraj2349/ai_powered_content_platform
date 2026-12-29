# Messages between the API and the worker

One example of every JSON message. Tests on both sides read these files, so a
change that only one side understands fails the build.

Every request goes to `/internal/...` and needs the `X-API-Key` header.

## Generation

| Request | Body | Answer |
|---|---|---|
| `POST generation/claim` | none | 200 `claimed-*.json`, or 204 if there is no work |
| `POST generation/{jobId}/plan` | `plan.json` | 204 |
| `POST generation/{jobId}/topics/{position}` | `topic-*.json` | 204 |
| `POST generation/{jobId}/renew` | `renew.json` | 204 |
| `POST generation/{jobId}/postpone` | `postpone.json` | 204 |
| `POST generation/{jobId}/fail` | `fail.json` | 204 |
| `POST generation/{jobId}/complete` | `complete.json` | 204 |

Sending the plan ends the claim: the learner now reviews the topics. After that
the job can be claimed again, with the topics as the learner wants them.

Every request about a job is answered with 409 if the worker's `attempt` is no
longer the current one. The worker must then drop the job.

## Videos

| Request | Body | Answer |
|---|---|---|
| `GET videos/searches?query=` | none | 200 `saved-search.json`, or `no-saved-search.json` |
| `POST videos/searches` | `save-search.json` | 204 |
| `POST videos/checks/claim` | none | 200 `claimed-checks.json`, or 204 if none are due |
| `POST videos/checks` | `checked.json` | 204 |
| `POST videos/repairs/claim` | none | 200 `claimed-repair.json`, or 204 if no topic needs a new video |
| `POST videos/repairs/{topicId}` | `repair.json` or `repair-nothing-found.json` | 204 |
