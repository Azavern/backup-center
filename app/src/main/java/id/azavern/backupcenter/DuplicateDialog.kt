package id.azavern.backupcenter

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource

internal val Tool.duplicateFeature get() = when (this) {
    Tool.CLONE -> DuplicateFeature.CLONE
    Tool.RENAME -> DuplicateFeature.RENAME
    Tool.ANIME -> DuplicateFeature.ORGANIZE
}

@Composable
internal fun DuplicateDialog(
    feature: DuplicateFeature, current: DuplicateRules, close: () -> Unit, save: (DuplicateRules) -> Unit
) {
    var rules by remember(current, feature) { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = close,
        icon = { Icon(painterResource(R.drawable.ic_copy), null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(stringResource(R.string.duplicates_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(feature.label))
                Candidate(stringResource(R.string.duplicates_recommended), !rules.custom) { rules = rules.copy(custom = false) }
                Candidate(stringResource(R.string.duplicates_custom), rules.custom) { rules = rules.copy(custom = true) }
                if (rules.custom) {
                    ToolSwitch(R.string.duplicates_name, rules.name) { rules = rules.copy(name = it) }
                    ToolSwitch(R.string.duplicates_size, rules.size) { rules = rules.copy(size = it) }
                    ToolSwitch(R.string.duplicates_date, rules.date) { rules = rules.copy(date = it) }
                    ToolSwitch(R.string.duplicates_checksum, rules.checksum) { rules = rules.copy(checksum = it) }
                    Text(stringResource(R.string.duplicates_explain))
                } else Text(stringResource(feature.recommendation))
            }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            TextButton({ close(); save(rules) }, enabled = rules.valid) { Text(stringResource(R.string.duplicates_save)) }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
}
