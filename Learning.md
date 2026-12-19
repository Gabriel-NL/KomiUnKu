Now we'll make the navbar functional and introduce **state management in Jetpack Compose**.

I checked your current implementation. Everything is in place for this step, and we won't need any additional libraries.

Our objective is:

**Online mode**
```text
+-----------------------------------------------+
|                                               |
|          Hello, this is screen Library        |
|                                               |
+-------------------- .---. --------------------+
|                    /     \                    |
|  Library  Updates (   I   ) Sources  Settings |
|                    \     /                    |
+---------------------'---'---------------------+
```

**Offline mode**
```text
+-----------------------------------------------+
|                                               |
|         Hello, this is screen My Mangas       |
|                                               |
+-------------------- .---. --------------------+
|                    /     \                    |
| My Mangas   Tags  (   O   ) Discovery Settings|
|                    \     /                    |
+---------------------'---'---------------------+
```

For now, switching modes will also return you to the first screen of the corresponding mode.

## 1. Settings.kt

You already have `StartupMode`. We need a separate enum for the application's current operating mode.

```kotlin
package com.gabriel.komiunku.settings

// ========== ENUMS ==========

enum class StartupMode {
    LOCAL,
    ONLINE,
    LATEST
}

enum class AppMode {
    ONLINE,
    OFFLINE
}

// ========== SETTINGS ==========

object AppSettings {
    var startupMode: StartupMode = StartupMode.LATEST
}
```

Why two enums?

| Enum | Responsibility |
|---|---|
| `StartupMode` | Determines how the application should start. |
| `AppMode` | Determines how the application is currently operating. |

`LATEST` makes sense as a startup preference, but the application cannot currently be operating in a mode called `LATEST`.

I'm treating your existing `LOCAL` startup preference as `OFFLINE` during execution.

## 2. Implement the individual screens

Let's start with `ui/Screens/LibraryScreen.kt`.

```kotlin
package com.gabriel.komiunku.ui.Screens

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

// ========== SCREENS ==========

@Composable
fun LibraryScreen() {
    Text("Hello, this is screen Library")
}
```

That's all a screen needs for now.

Repeat the same structure for the remaining files, changing the function name and text.

| File | Function | Displayed name |
|---|---|---|
| `LibraryScreen.kt` | `LibraryScreen()` | Library |
| `UpdatesScreen.kt` | `UpdatesScreen()` | Updates |
| `SourcesScreen.kt` | `SourcesScreen()` | Sources |
| `SettingsScreen.kt` | `SettingsScreen()` | Settings |
| `MyMangasScreen.kt` | `MyMangasScreen()` | My Mangas |
| `TagsScreen.kt` | `TagsScreen()` | Tags |
| `DiscoveryScreen.kt` | `DiscoveryScreen()` | Discovery |

Leave `MangaScreen.kt` and `ReaderScreen.kt` empty for now. They aren't directly accessible through the navbar.

## 3. Create Screen.kt

Create a file inside `ui` called `Screen.kt`.

```text
ui/
├── MainScreen.kt
├── Screen.kt          ← Here
├── Components/
├── Screens/
└── theme/
```

We'll use another enum to identify each available screen.

```kotlin
package com.gabriel.komiunku.ui

// ========== ENUMS ==========

enum class Screen(val label: String) {
    LIBRARY("Library"),
    UPDATES("Updates"),
    SOURCES("Sources"),
    SETTINGS("Settings"),
    MY_MANGAS("My Mangas"),
    TAGS("Tags"),
    DISCOVERY("Discovery")
}
```

Notice that Kotlin enums can have properties.

For example:

```kotlin
Screen.LIBRARY.label
```

Returns:

```text
Library
```

And:

```kotlin
Screen.MY_MANGAS.label
```

Returns:

```text
My Mangas
```

This allows us to associate each screen with its navbar label.

## 4. BottomNavigationBar.kt

Now we'll modify your existing component.

Instead of hardcoding which buttons appear, we'll determine them according to the current mode.

```kotlin
package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gabriel.komiunku.settings.AppMode
import com.gabriel.komiunku.ui.Screen

// ========== COMPONENTS ==========

@Composable
fun BottomNavigationBar(
    currentMode: AppMode,
    onScreenSelected: (Screen) -> Unit,
    onModeSwitch: () -> Unit
) {
    val screens = when (currentMode) {
        AppMode.ONLINE -> {
            listOf(
                Screen.LIBRARY,
                Screen.UPDATES,
                Screen.SOURCES,
                Screen.SETTINGS
            )
        }

        AppMode.OFFLINE -> {
            listOf(
                Screen.MY_MANGAS,
                Screen.TAGS,
                Screen.DISCOVERY,
                Screen.SETTINGS
            )
        }
    }

    val switchLabel = when (currentMode) {
        AppMode.ONLINE -> {
            "I"
        }

        AppMode.OFFLINE -> {
            "O"
        }
    }

    NavigationBar {
        screens.forEachIndexed { index, screen ->

            if (index == 2) {
                FilledIconButton(
                    onClick = onModeSwitch,
                    shape = CircleShape,
                    modifier = Modifier.size(48.dp)
                ) {
                    Text(switchLabel)
                }
            }

            TextButton(
                onClick = {
                    onScreenSelected(screen)
                },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text(
                    text = screen.label,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}
```

### Wait, where did the five buttons go?

Previously, we manually declared every button.

Now we iterate through a list containing four screens and insert the switch button before the third screen.

```text
Index 0 → Library
Index 1 → Updates
          Switch
Index 2 → Sources
Index 3 → Settings
```

That's what this condition does:

```kotlin
if (index == 2) {
    // Create the switch button
}
```

The switch is independent of the list because it performs an action instead of opening a screen.

### What are these parameters?

```kotlin
currentMode: AppMode
```

The current application mode.

```kotlin
onScreenSelected: (Screen) -> Unit
```

A function received as a parameter, called whenever a screen button is clicked.

The C# equivalent would be approximately:

```csharp
Action<Screen> onScreenSelected
```

And:

```kotlin
onModeSwitch: () -> Unit
```

The equivalent of:

```csharp
Action onModeSwitch
```

This allows the navbar to report clicks while `MainScreen` decides what happens.

## 5. MainScreen.kt

This is where the application's current state will live for now.

```kotlin
package com.gabriel.komiunku.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.gabriel.komiunku.settings.AppMode
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.settings.StartupMode
import com.gabriel.komiunku.ui.Components.BottomNavigationBar
import com.gabriel.komiunku.ui.Screens.*
import com.gabriel.komiunku.ui.theme.KomiUnKuTheme

// ========== SCREENS ==========

@Composable
fun MainScreen() {

    // ========== STATE ==========

    var currentMode by rememberSaveable {
        mutableStateOf(
            when (AppSettings.startupMode) {
                StartupMode.LOCAL -> {
                    AppMode.OFFLINE
                }

                StartupMode.ONLINE -> {
                    AppMode.ONLINE
                }

                StartupMode.LATEST -> {
                    AppMode.ONLINE
                }
            }
        )
    }

    var currentScreen by rememberSaveable {
        mutableStateOf(
            when (currentMode) {
                AppMode.ONLINE -> {
                    Screen.LIBRARY
                }

                AppMode.OFFLINE -> {
                    Screen.MY_MANGAS
                }
            }
        )
    }

    // ========== ACTIONS ==========

    fun switchMode() {
        if (currentMode == AppMode.ONLINE) {
            currentMode = AppMode.OFFLINE
            currentScreen = Screen.MY_MANGAS
        } else {
            currentMode = AppMode.ONLINE
            currentScreen = Screen.LIBRARY
        }
    }

    // ========== LAYOUT ==========

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            BottomNavigationBar(
                currentMode = currentMode,
                onScreenSelected = { screen ->
                    currentScreen = screen
                },
                onModeSwitch = {
                    switchMode()
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            ScreenContent(currentScreen)
        }
    }
}

// ========== COMPONENTS ==========

@Composable
private fun ScreenContent(currentScreen: Screen) {
    when (currentScreen) {
        Screen.LIBRARY -> {
            LibraryScreen()
        }

        Screen.UPDATES -> {
            UpdatesScreen()
        }

        Screen.SOURCES -> {
            SourcesScreen()
        }

        Screen.SETTINGS -> {
            SettingsScreen()
        }

        Screen.MY_MANGAS -> {
            MyMangasScreen()
        }

        Screen.TAGS -> {
            TagsScreen()
        }

        Screen.DISCOVERY -> {
            DiscoveryScreen()
        }
    }
}

// ========== PREVIEW ==========

@Preview(showBackground = true)
@Composable
fun MainScreenPreview() {
    KomiUnKuTheme {
        MainScreen()
    }
}
```

## 6. Understanding the most important part

Pay particular attention to this declaration:

```kotlin
var currentMode by rememberSaveable {
    mutableStateOf(AppMode.ONLINE)
}
```

Why don't we simply write this?

```kotlin
var currentMode = AppMode.ONLINE
```

Because Compose needs to know when the value changes so it can update the interface.

| Keyword | Responsibility |
|---|---|
| `var` | Allows the value to change. |
| `by` | Delegates reading and writing to the state object. |
| `rememberSaveable` | Preserves the state across recompositions and supported activity recreation. |
| `mutableStateOf` | Creates observable state that Compose can react to. |

When you execute:

```kotlin
currentMode = AppMode.OFFLINE
```

Compose automatically updates the affected UI.

You don't need to manually call something like:

```kotlin
RefreshNavbar()
RedrawScreen()
UpdateButtons()
```

This process is called **recomposition**.

## 7. How everything communicates

When clicking the switch:

```text
User clicks I
      │
      ▼
BottomNavigationBar
      │
      └── onModeSwitch()
                │
                ▼
           MainScreen
                │
                └── switchMode()
                       │
                       ├── currentMode = OFFLINE
                       └── currentScreen = MY_MANGAS
                                │
                                ▼
                         Recomposition
                                │
                 ┌──────────────┴──────────────┐
                 ▼                             ▼
         Navbar updates                 Screen updates
         I becomes O                    MyMangasScreen()
         Labels change
```

## 8. MainActivity.kt

**No changes required.** Your existing implementation already calls `MainScreen()` correctly.

---

Once implemented, you should have seven functional placeholder screens and a working mode switch.

Three things are intentionally pending:

- **LATEST:** Temporarily defaults to online until we implement persistent settings.
- **Transitions:** Screen changes are instantaneous until we implement horizontal sliding.
- **Selected button:** No visual highlighting yet for the active screen.

I haven't modified your files or compiled this example. You can test the interaction using Android Studio's interactive Compose Preview or by running the application.