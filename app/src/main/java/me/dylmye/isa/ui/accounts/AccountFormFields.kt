package me.dylmye.isa.ui.accounts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import me.dylmye.isa.ui.components.rememberDisplayTextState

/**
 * A read-only dropdown over [options], showing the label of [selectedId].
 *
 * [fieldModifier] is applied to the text field rather than the surrounding box, so focus modifiers
 * such as `restoreFocusAfterConfigChange` can target the focusable node.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OptionDropdownField(
  label: String,
  options: List<PickerOption>,
  selectedId: String?,
  onSelected: (String) -> Unit,
  modifier: Modifier = Modifier,
  testTag: String? = null,
  fieldModifier: Modifier = Modifier,
) {
  var expanded by remember { mutableStateOf(false) }
  val selectedLabel = options.firstOrNull { it.id == selectedId }?.label

  ExposedDropdownMenuBox(
    expanded = expanded,
    onExpandedChange = { expanded = it },
    modifier = modifier.fillMaxWidth(),
  ) {
    OutlinedTextField(
      state = rememberDisplayTextState(selectedLabel ?: ""),
      readOnly = true,
      label = { Text(label) },
      lineLimits = TextFieldLineLimits.SingleLine,
      trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
      modifier =
        Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
          .fillMaxWidth()
          .then(testTag?.let { Modifier.testTag(it) } ?: Modifier)
          .then(fieldModifier),
    )
    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
      options.forEach { option ->
        DropdownMenuItem(
          text = {
            Column {
              Text(option.label)
              option.description?.let { description ->
                Text(
                  text = description,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          },
          onClick = {
            onSelected(option.id)
            expanded = false
          },
        )
      }
    }
  }
}

/** A disabled field used to show a value that cannot be edited (e.g. provider, opening year). */
@Composable
fun ReadOnlyField(label: String, value: String, modifier: Modifier = Modifier) {
  OutlinedTextField(
    state = rememberDisplayTextState(value),
    enabled = false,
    label = { Text(label) },
    lineLimits = TextFieldLineLimits.SingleLine,
    modifier = modifier.fillMaxWidth(),
  )
}

/** The "Flexible?" switch with its explanatory note. The whole row toggles, so its label and note
 * are announced with the switch rather than as separate text. */
@Composable
fun FlexibleField(
  flexible: Boolean,
  onFlexibleChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .toggleable(value = flexible, role = Role.Switch, onValueChange = onFlexibleChange),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text("Flexible", style = MaterialTheme.typography.bodyLarge)
      Text(
        text = "Check with your bank whether this ISA is flexible.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(checked = flexible, onCheckedChange = null)
  }
}
