package com.suriya.wellness.ui.timers

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.suriya.wellness.R
import com.suriya.wellness.core.DispatcherProvider
import com.suriya.wellness.data.timers.TimersRepository
import com.suriya.wellness.data.usage.AppInfoProvider
import com.suriya.wellness.ui.components.DetailScaffold
import com.suriya.wellness.ui.usage.AppIcon
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import javax.inject.Inject

data class PickableApp(val packageName: String, val label: String)

@HiltViewModel
class AppPickerViewModel @Inject constructor(
    private val appInfo: AppInfoProvider,
    private val timers: TimersRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _apps = MutableStateFlow<List<PickableApp>?>(null)
    val apps: StateFlow<List<PickableApp>?> = _apps.asStateFlow()

    init {
        viewModelScope.launch {
            val timed = timers.allConfigs().map { it.packageName }.toSet()
            _apps.value = withContext(dispatchers.io) {
                val never = appInfo.neverTimed()
                val collator = Collator.getInstance()
                appInfo.launchable()
                    .filter { it !in never && it !in timed }
                    .map { PickableApp(it, appInfo.label(it)) }
                    .sortedWith { a, b -> collator.compare(a.label, b.label) }
            }
        }
    }
}

/** "Add app": a searchable list of apps that can get a timer (spec: Screens 4). */
@Composable
fun AppPickerScreen(onBack: () -> Unit, viewModel: AppPickerViewModel = hiltViewModel()) {
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }

    DetailScaffold(title = stringResource(R.string.picker_title), onBack = onBack) {
        item(key = "search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.picker_search)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        }
        val list = apps ?: return@DetailScaffold
        val shown = list.filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }
        if (shown.isEmpty()) {
            item(key = "none") { Text(stringResource(R.string.picker_none)) }
        }
        items(shown, key = { it.packageName }) { app ->
            ListItem(
                modifier = Modifier.clickable { picked = app.packageName },
                leadingContent = { AppIcon(app.packageName) },
            ) { Text(app.label) }
        }
    }

    picked?.let { pkg ->
        TimerConfigSheet(pkg, onDismiss = { picked = null }, onDone = {
            picked = null
            onBack()
        })
    }
}
