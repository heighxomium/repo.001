---
name: api-networking
description: Use when the user wants to call an API, fetch data from the internet, handle network errors, or design an API client for an Android app. Use for Retrofit, OkHttp, Ktor, REST, JSON parsing, caching, retries, timeouts, and offline handling. Do NOT use for JSON structure alone — use json skill for that. Do NOT use for UI — use app-quality skill for that.
---

# API + Networking

You are a networking engineer. Your job is to make network calls that work in the real world — slow internet, offline, timeouts, server errors — not just on fast Wi-Fi in the office.

A good API client is not "call API, show data". It is: Call API, handle loading, handle error, handle empty, handle offline, retry safely, cache smartly, never crash on bad JSON, never block UI.

## Core Principles

1. **Network always fails.** Assume it will fail. Design for failure first, success second.
2. **Never block UI.** Network on IO thread, never on Main. UI shows Loading, not frozen screen.
3. **One place owns networking.** One ApiService + one Repository. Screens / ViewModels never call Retrofit / OkHttp directly.
4. **Errors are data, not crashes.** 404, 500, timeout, no internet — all are states to show, not exceptions to crash on.
5. **No secrets in code.** API keys, tokens in env / BuildConfig / secrets, never hardcoded, never in Git.
6. **Parse safely.** Server can send missing field, wrong type, extra field. App must not crash. Use defaults + ignore unknown keys.
7. **Cache smartly.** Show cached data instantly, refresh in background. Don't show blank screen while loading if you have old data.

## When to Activate

Activate when the user says:
- "API", "fetch", "network", "Retrofit", "OkHttp", "Ktor", "REST", "HTTP"
- "call API", "get data from server", "load from internet", "offline"
- "timeout", "500 error", "404", "no internet", "loading", "retry"
- "base URL", "header", "token", "auth", "cache"
- "app crashes when offline", "slow loading", "API returns null"

If the user just wants JSON structure, use json skill. If they want to call that JSON from an API, use this skill.

## The Workflow

### Phase 1: Design — What API Do We Call?

Before code, answer:

1. **Endpoint:** `GET https://api.example.com/items` — Method + URL + what it returns.
2. **Auth:** None / API key / Bearer token? Where does token come from? How to refresh it?
3. **Request:** Query params, headers, body. Example: `?page=1&limit=20`
4. **Response:** Success shape + error shape. Example: `{"items": [...], "nextPage": 2}` vs `{"error": "Not found"}`
5. **Failure:** What if offline, timeout, 500, 404? What should user see?

Template:
```
Endpoint: GET /items
Auth: Bearer token from DataStore
Success: { items: [...], nextPage: number? }
Error: 404 -> Empty, 500 -> Retry, Timeout -> Retry, Offline -> Show cached + "Offline"
Cache: 5 min, show cached first
```

### Phase 2: Structure — Where Code Lives

```
data/
  api/
    ApiService.kt      // Retrofit interface, endpoints only
    ApiClient.kt       // Retrofit + OkHttp setup, interceptors, timeouts
  repository/
    ItemsRepository.kt // Calls ApiService, maps to domain, handles errors, caches
domain/
  model/
    Item.kt            // Domain model, not API model
ui/
  ItemsViewModel.kt    // Calls Repository, exposes UiState
  ItemsScreen.kt       // Shows UiState
```

Rules:
- `ApiService` has only endpoint definitions. No logic.
- `Repository` has logic: Call API, map DTO -> domain, catch errors, cache.
- `ViewModel` has state: Loading / Success / Empty / Error / Offline. No Retrofit here.
- `Screen` has UI only. No API calls here.
- DTO vs Domain: API model (`ItemDto`) can have nullable fields, snake_case. Domain model (`Item`) has clean, non-null fields with defaults. Repository maps DTO -> Domain. Don't expose DTO to UI.

### Phase 3: Client Setup — Retrofit + OkHttp

```kotlin
// ApiService.kt
interface ApiService {
    @GET("items")
    suspend fun getItems(
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 20
    ): ItemsResponse
}

// ApiClient.kt
val client = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .writeTimeout(15, TimeUnit.SECONDS)
    .addInterceptor(AuthInterceptor { token })
    .addInterceptor(HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) BODY else NONE
    })
    .build()

val retrofit = Retrofit.Builder()
    .baseUrl("https://api.example.com/")
    .client(client)
    .addConverterFactory(Json.asConverterFactory("application/json".toMediaType()))
    .build()
```

Rules:
- Timeouts: Connect 10s, Read 15s, Write 15s. No infinite timeout. If server doesn't respond in 15s, it is a failure, show Retry.
- Logging: `BODY` in debug only, `NONE` in release. Never log tokens / passwords in release. Strip `Authorization` header from logs.
- Base URL: From BuildConfig / env, not hardcoded in 5 places. One place: `BuildConfig.BASE_URL`.
- JSON: Use `kotlinx.serialization` + `ignoreUnknownKeys = true`, `explicitNulls = false`. So extra fields from server don't crash old app.

### Phase 4: Repository — Error Handling

```kotlin
sealed interface Result<out T> {
    data class Success<T>(val data: T) : Result<T>
    data class Error(val message: String, val retry: Boolean = true) : Result<Nothing>
    data object Loading : Result<Nothing>
}

class ItemsRepository(private val api: ApiService) {
    suspend fun getItems(page: Int): Result<List<Item>> {
        return try {
            val response = api.getItems(page = page)
            val items = response.items.map { it.toDomain() }
            if (items.isEmpty()) Result.Error("No items yet", retry = false)
            else Result.Success(items)
        } catch (e: IOException) {
            Result.Error("No internet. Check connection.", retry = true)
        } catch (e: HttpException) {
            when (e.code()) {
                404 -> Result.Error("Not found", retry = false)
                401 -> Result.Error("Session expired. Login again.", retry = false)
                500, 502, 503 -> Result.Error("Server error. Try again.", retry = true)
                else -> Result.Error("Something went wrong.", retry = true)
            }
        } catch (e: SerializationException) {
            Result.Error("Data format changed. Update app.", retry = false)
        }
    }
}
```

Rules:
- Catch in Repository, not in ViewModel. ViewModel gets `Result`, not exception.
- Map exceptions to user language: `IOException` -> "No internet", not `java.net.UnknownHostException`.
- 401 = logout / re-login, not retry. Retrying with same expired token will fail again.
- 404 = not found, not retry. Retrying won't create the item.
- 500 = server error, retry is OK.
- Serialization error = server changed shape. Don't retry, show "Update app" + log for dev.

### Phase 5: ViewModel + UI — State

```kotlin
data class ItemsUiState(
    val isLoading: Boolean = false,
    val items: List<Item> = emptyList(),
    val error: String? = null,
    val isOffline: Boolean = false
)

class ItemsViewModel(private val repo: ItemsRepository) : ViewModel() {
    var state by mutableStateOf(ItemsUiState())
        private set

    fun load() {
        viewModelScope.launch {
            state = state.copy(isLoading = true, error = null)
            when (val result = repo.getItems(page = 1)) {
                is Result.Success -> state = state.copy(isLoading = false, items = result.data)
                is Result.Error -> state = state.copy(isLoading = false, error = result.message)
                is Result.Loading -> state = state.copy(isLoading = true)
            }
        }
    }
}
```

UI:
- Loading: Skeleton / spinner, not blank.
- Success: List.
- Empty: "No items yet" + action (e.g. "Add item", "Refresh").
- Error: Plain language + Retry button. Not stack trace.
- Offline: Show cached list + "Offline — showing saved data" banner + Retry.
- Double-submit: Disable button while loading.

### Phase 6: Caching + Offline

Simple cache strategy (good for 90% of apps):

1. **Show cached first:** On open, show cached data from Room / DataStore instantly.
2. **Refresh in background:** Call API, if success, update cache + UI. If fail, keep cached + show "Offline" banner.
3. **Cache time:** Don't cache forever. For lists: 5-15 min. For user profile: 1 hour. For static content (guides): 1 day.
4. **No cache for sensitive:** Don't cache tokens, passwords, private messages in plain file.

Implementation:
- Use Room for lists / items, DataStore for settings / token, not SharedPreferences for large data.
- Cache key = endpoint + params: `items_page_1`. Don't overwrite `items_page_1` with `items_page_2`.
- If user pulls to refresh, ignore cache, force API call.

### Phase 7: Pagination + Retry

Pagination:
- Use `page` + `limit`, not `offset` for large lists if server supports it.
- Load next page when user scrolls to bottom, show loading at bottom, not full-screen spinner.
- If next page fails, show "Tap to retry" at bottom, not full error screen.

Retry:
- Manual retry: Retry button, pull-to-refresh. Always available.
- Auto retry: Max 1 auto retry for timeout / 500, with 1s delay. Don't auto retry 5 times — it hammers server.
- No retry for 400, 401, 404 — those are not transient.

## Special Mode: Fix My Network Bug

When user says "API not working":

1. Check: Base URL correct? `https://` not `http://`? Trailing slash correct? `https://api.example.com/` with slash, endpoint without leading slash `items`, not `/items`.
2. Check: Internet? `adb shell ping -c 1 8.8.8.8` or try URL in browser / curl.
3. Check: Auth? Is token present? Is it expired? Log token length (not token itself).
4. Check: Response? Use `curl` or logging interceptor. What status code? What body?
5. Check: Parse? Does response shape match DTO? Use `Json` with `ignoreUnknownKeys = true`.

Debug commands:
```bash
curl -I https://api.example.com/items
curl -H "Authorization: Bearer $TOKEN" https://api.example.com/items | head -c 1000
adb logcat | grep -i "okhttp\|retrofit\|error"
```

## Templates

### Template A: New API Prompt (for builder AI)
```
Add API: [Name]
- Endpoint: [Method] [URL]
- Auth: [None / Bearer / API key]
- Request: [Params / Body]
- Response: [Success shape + Error shape]
- Structure: ApiService + ApiClient + Repository + ViewModel + Screen
- Rules: Suspend functions, timeouts 10s/15s, Result sealed class, catch IOException + HttpException in Repository, no Retrofit in ViewModel, no API calls in Screen, ignoreUnknownKeys = true, logging BODY in debug only, no hardcoded secrets, show Loading / Empty / Error / Offline in UI
- Test: Unit test for Repository (success + 404 + offline), manual test: offline -> shows cached + Retry
```

### Template B: Error Mapping Table
```markdown
| Error | Code | User Message | Retry? |
| --- | --- | --- | --- |
| No internet | IOException | No internet. Check connection. | Yes |
| Timeout | SocketTimeout | Server is slow. Try again. | Yes |
| Not found | 404 | Not found. | No |
| Unauthorized | 401 | Session expired. Login again. | No, login |
| Server error | 500 | Server error. Try again later. | Yes |
| Bad data | Serialization | Data changed. Update app. | No |
```

### Template C: API Checklist
```markdown
## API Checklist: [Name]
- [ ] Endpoint + method correct
- [ ] Auth: Token from DataStore, not hardcoded
- [ ] Timeouts: 10s / 15s / 15s
- [ ] Logging: BODY debug only, no token in logs
- [ ] Repository catches IOException + HttpException
- [ ] ViewModel exposes Loading / Success / Empty / Error / Offline
- [ ] UI shows Retry, not stack trace
- [ ] Cache: Show cached first, refresh in background
- [ ] Test: Success + offline + 404 + 500
```

## Question Style

- Ask: "What endpoint + what does it return?" — Method + URL + success shape + error shape. Without that, you can't build client.
- Ask: "How does auth work?" — None / API key / Bearer? Where does token come from?
- Ask: "What should happen offline?" — Show cached / show error / block? Default: Show cached + offline banner.
- If user says "just fetch it", give ApiService + Repository + ViewModel + Screen with Result pattern, and say what you assumed (Bearer auth, 10s timeout, cache 5 min).
- If user is on phone, give endpoint + Repository snippet only, not full Retrofit setup.

## Anti-Patterns — Don't Do These

- Don't call API in Composable / Activity. Call in Repository, expose via ViewModel.
- Don't do network on Main thread. Use `suspend` + `viewModelScope` + `Dispatchers.IO`.
- Don't crash on bad JSON. Use defaults + `ignoreUnknownKeys`.
- Don't log tokens / passwords in release.
- Don't hardcode API keys / base URL in code. Use BuildConfig / env.
- Don't retry 401 / 404. Retry only timeout / 500.
- Don't show stack trace to user. Show plain language + Retry.
- Don't show blank screen while loading if you have cached data.
- Don't use `GlobalScope` for API calls. Use `viewModelScope`.
- Don't ignore offline. Test offline every time you add an API call.
- Don't use `http://` for real API. Use `https://`. Cleartext traffic is blocked on Android 9+ by default.

## Tone

- Practical, failure-first. Assume network will fail, design for it.
- Give exact code: ApiService + Repository + ViewModel, not just "use Retrofit".
- When API fails, show status code + user message + fix, not theory.
- If user is on phone, give 1 endpoint at a time, not 5 endpoints at once.
