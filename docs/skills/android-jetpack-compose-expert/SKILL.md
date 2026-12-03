---
name: android-jetpack-compose-expert
description: "Expert guidance for building modern Android UIs with Jetpack Compose, covering state management, navigation, performance, and Material Design 3."
risk: safe
source: community
date_added: "2026-02-27"
---

# Android Jetpack Compose Expert

## Overview

A comprehensive guide for building production-quality Android applications using Jetpack Compose. This skill covers architectural patterns, state management with ViewModels, navigation type-safety, and performance optimization techniques.

## When to Use This Skill

- Use when starting a new Android project with Jetpack Compose.
- Use when migrating legacy XML layouts to Compose.
- Use when implementing complex UI state management and side effects.
- Use when optimizing Compose performance (recomposition counts, stability).
- Use when setting up Navigation with type safety.

## Environment

Check what you can do before you start, and use the first tier that matches:

1. **Shell and repository (CLI agents):** Run ktlint and detekt in the terminal for Kotlin changes using `kotlin-static-analysis`, then run `./gradlew`, Android Lint, and unit tests when available. Use Android Studio or Layout Inspector only if the user has them.
2. **Repository access without a shell (web agents):** You can read and edit files, and may be able to open pull requests. Verify through CI if you can push a branch and read the workflow result. If you cannot, say that tests were not run.
3. **Chat only (app agents, or no file access):** You cannot read the project. Work from the code the user pastes. Give complete composables with their imports, state any assumed Compose BOM version, and ask the user to run the build and paste errors or screenshots.

In every tier, do not say UI code compiles, renders correctly, or passes tests unless a tool or the user showed the result.

## Step-by-Step Guide

### 1. Project Setup & Dependencies

Ensure your `libs.versions.toml` includes the necessary Compose BOM and libraries.

```toml
[versions]
composeBom = "2024.02.01"
activityCompose = "1.8.2"

[libraries]
androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-ui-graphics = { group = "androidx.compose.ui", name = "ui-graphics" }
androidx-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
androidx-material3 = { group = "androidx.compose.material3", name = "material3" }
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
```

### 2. State Management Pattern (MVI/MVVM)

Use `ViewModel` with `StateFlow` to expose UI state. Avoid exposing `MutableStateFlow`.

```kotlin
// UI State Definition
data class UserUiState(
    val isLoading: Boolean = false,
    val user: User? = null,
    val error: String? = null
)

// ViewModel
class UserViewModel @Inject constructor(
    private val userRepository: UserRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(UserUiState())
    val uiState: StateFlow<UserUiState> = _uiState.asStateFlow()

    fun loadUser() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val user = userRepository.getUser()
                _uiState.update { it.copy(user = user, isLoading = false) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message, isLoading = false) }
            }
        }
    }
}
```

### 3. Creating the Screen Composable

Consume the state in a "Screen" composable and pass data down to stateless components.

```kotlin
@Composable
fun UserScreen(
    viewModel: UserViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    UserContent(
        uiState = uiState,
        onRetry = viewModel::loadUser
    )
}

@Composable
fun UserContent(
    uiState: UserUiState,
    onRetry: () -> Unit
) {
    Scaffold { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when {
                uiState.isLoading -> CircularProgressIndicator()
                uiState.error != null -> ErrorView(uiState.error, onRetry)
                uiState.user != null -> UserProfile(uiState.user)
            }
        }
    }
}
```

The dependency versions above are historical examples, not a current recommended stack. Type-safe navigation additionally needs compatible Navigation Compose and Kotlin serialization plugin/dependency; lifecycle collection and Hilt need their own dependencies/imports/setup. Fragments require project User/Repository/View components. Trigger initial loading deliberately (for example in ViewModel init or a keyed effect); onRetry alone does not load the first user. Avoid overlapping load jobs and exposing raw server exception messages in UI.

## Examples

### Example 1: Type-Safe Navigation

Using the new Navigation Compose Type Safety (available in recent versions).

```kotlin
// Define Destinations
@Serializable
object Home

@Serializable
data class Profile(val userId: String)

// Setup NavHost
@Composable
fun AppNavHost(navController: NavHostController) {
    NavHost(navController, startDestination = Home) {
        composable<Home> {
            HomeScreen(onNavigateToProfile = { id ->
                navController.navigate(Profile(userId = id))
            })
        }
        composable<Profile> { backStackEntry ->
            val profile: Profile = backStackEntry.toRoute()
            ProfileScreen(userId = profile.userId)
        }
    }
}
```

## Best Practices

- ✅ **Do:** Use `remember` and `derivedStateOf` to minimize unnecessary calculations during recomposition.
- ✅ **Do:** Use `@Immutable`/`@Stable` only when the type actually honors that contract; do not annotate a mutable collection to hide instability. Prefer immutable data and inspect compiler reports ([Android guidance](https://developer.android.com/develop/ui/compose/performance/stability/fix)).
- ✅ **Do:** Use `LaunchedEffect` for one-off side effects (like showing a Snackbar) triggered by state changes.
- ❌ **Don't:** Perform expensive operations (like sorting a list) directly inside the Composable function body without `remember`.
- ❌ **Don't:** Pass `ViewModel` instances down to child components. Pass only the data (state) and lambda callbacks (events).

## Troubleshooting

**Problem:** Infinite Recomposition loop.
**Solution:** New object allocation alone is not an infinite loop. Check for a feedback cycle updating observed state inside the composition phase instead of a side-effect or callback. Use Layout Inspector to debug recomposition counts.

## Verification Without a Compiler

Use this section when you cannot run Gradle, Android Studio, the Compose Preview, or Layout Inspector in this session.

- **If you can push and read CI:** Follow the `android-ci-verification` skill for the push, PR, watch, and fix loop.
- **If you cannot run anything:** Keep the change small, list the checks that still need to run, and ask the user for the build output or a screenshot if the UI needs visual review.

1. **Replace visual tools with the evidence you can get.**
   - Compile errors and unit test results: read the CI step summary and `build.log` in the uploaded `android-reports-*` artifact, or the build output the user pastes.
   - Visual output: use screenshot tests (for example Paparazzi or Roborazzi) if the project already has them. These run on the JVM with no emulator, and the images are uploaded as artifacts.
   - Compose behavior: use `createComposeRule` in unit tests with Robolectric if the project already uses it. Otherwise test the ViewModel state and keep composables stateless so the logic is testable without rendering.
2. **Do not invent dependencies.** Check `libs.versions.toml` before adding a Compose, Navigation, Hilt, or lifecycle artifact. Use the versions already in the project. If a new one is needed, add it in its own commit and state the reason in the PR body.
3. **Check recomposition risks by reading code.** Without Layout Inspector, look for these patterns:
   - Lambdas or objects created in the composition body and passed to stateful children.
   - Unstable parameters (`List`, `Map`, or mutable classes) passed to frequently recomposed composables.
   - State written during composition rather than in callbacks or `LaunchedEffect`.
   If performance matters, enable Compose compiler reports in CI with a Gradle property and read the generated files in the artifact. Ask before changing the build configuration.
4. **Self-check before the first push:**
   - `@Composable` functions are called only from composable scope.
   - Each `collectAsStateWithLifecycle` and `NavHost` import matches a dependency that exists in the version catalog.
   - Type-safe navigation routes are `@Serializable` and the serialization plugin is applied.
   - `Modifier` is the first optional parameter and is passed to the root layout.
5. **Read CI errors by pattern.** `Unresolved reference` on a Compose symbol usually means a missing import or a dependency that is not in the BOM. `Cannot infer type` on a `remember` or `collectAsState` call usually means a missing type argument. `Composable invocations can only happen from the context of a @Composable function` means a helper is missing `@Composable`.
6. **Do not disable lint or skip tests to pass CI.** Fix the composable.

## Limitations
- Use this skill only when the task clearly matches the scope described above.
- Do not treat the output as a substitute for environment-specific validation, testing, or expert review.
- Stop and ask for clarification if required inputs, permissions, safety boundaries, or success criteria are missing.
