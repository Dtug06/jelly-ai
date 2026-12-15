# Provider protocol probe

The streaming subtest requires HTTP 200 SSE, multiple text deltas, finish `stop`, a `[DONE]` marker and no malformed, interrupted or trailing incomplete frames. Exit `0` means required subtests passed, `1` means a failed subtest or execution error, and `2` means missing configuration. Optional unavailable usage is reported separately. Run the offline parser regression with `node --test tools/provider-probe/stream.test.mjs` from the repository root. The independent `reliability.test.mjs` fixtures remain simulated evidence.

Runs at most six bounded synthetic requests to the owner-selected `https://modelapi.vn/v1` Chat Completions endpoint. This probes a candidate protocol; success of one case does not prove full compatibility, schema enforcement or privacy. A fixed synthetic temperature is returned locally for the tool continuation. No real weather call occurs.

In a private PowerShell session set `JELLY_PROVIDER_API_KEY` using your secret manager; never place it in a command history, file, frontend variable or chat. Then:

```powershell
$env:JELLY_PROVIDER_BASE_URL = 'https://modelapi.vn/v1'
$env:JELLY_PROVIDER_MODEL = 'gpt-6-sol'
node tools/provider-probe/probe.mjs
```

The probe limits each response to 128 tokens and each request to 30 seconds, does not retry or follow redirects, and prints sanitized metadata only. It does not implement a production gateway. Some capability cases, including stream interruption, schema enforcement, streaming tools and provider-side cancellation, require separate tests. Do not infer zero retention from any API option. The provider may charge for successful requests.
