package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType

// Kept in the form's ViewModel only, so rotation doesn't persist sharing links to a Bundle.
class SharedFolderInput(val target: Boolean, val value: String = "")

@Composable
fun SharedFolderFields(form: ToolForm, vm: AppModel) {
    fun update(input: SharedFolderInput?) = vm.change { it.copy(tool = form.copy(sharedInput = input)) }
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(stringResource(R.string.clone_shared_hint), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            OutlinedButton({ update(SharedFolderInput(false)) }, Modifier.heightIn(min = Space.minTarget)) {
                Text(stringResource(R.string.clone_link_source))
            }
            OutlinedButton({ update(SharedFolderInput(true)) }, Modifier.heightIn(min = Space.minTarget)) {
                Text(stringResource(R.string.clone_link_target))
            }
        }
    }
}

@Composable
internal fun SharedFolderDialog(form: ToolForm, vm: AppModel) {
    val input = form.sharedInput ?: return
    fun update(input: SharedFolderInput?) = vm.change { it.copy(tool = form.copy(sharedInput = input)) }
    val dismiss = { update(null) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(if (input.target) R.string.clone_link_target else R.string.clone_link_source)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                Text(stringResource(if (input.target) R.string.clone_target_hint else R.string.clone_source_hint))
                OutlinedTextField(
                    input.value, { update(SharedFolderInput(input.target, it)) }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text(stringResource(R.string.clone_link_field)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                )
            }
        },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            Button({
                dismiss()
                vm.sharedFolder(input.value, input.target)
            }, enabled = input.value.isNotBlank()) { Text(stringResource(R.string.clone_link_use)) }
        }
    )
}
