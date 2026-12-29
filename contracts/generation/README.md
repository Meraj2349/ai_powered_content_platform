# Messages between the API and the worker

One example of every JSON message. Tests on both sides read these files, so a
change that only one side understands fails the build.

| Request (`/internal/generation/...`, `X-API-Key` header) | Body | Answer |
|---|---|---|
| `POST claim` | none | 200 `claimed-*.json`, or 204 if there is no work |
| `POST {jobId}/plan` | `plan.json` | 204 |
| `POST {jobId}/topics/{position}` | `topic-*.json` | 204 |
| `POST {jobId}/renew` | `renew.json` | 204 |
| `POST {jobId}/postpone` | `postpone.json` | 204 |
| `POST {jobId}/fail` | `fail.json` | 204 |
| `POST {jobId}/complete` | `complete.json` | 204 |

Every request about a job is answered with 409 if the worker's `attempt` is no
longer the current one. The worker must then drop the job.
