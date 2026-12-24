package io.github.xororz.localdream.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.xororz.localdream.R

private val wildcardExamples = listOf(
    "{a|b|c}" to R.string.wildcard_help_one,
    "{|hat}" to R.string.wildcard_help_empty,
    "{3::a|b}" to R.string.wildcard_help_weight,
    "{a|{b|c}}" to R.string.wildcard_help_nest,
    "{2\$\$a|b|c}" to R.string.wildcard_help_count,
    "{1-3\$\$a|b|c}" to R.string.wildcard_help_range,
    "{2-\$\$a|b|c}" to R.string.wildcard_help_open_range,
    "{2\$\$ and \$\$a|b|c}" to R.string.wildcard_help_separator,
    "\\{a|b\\}" to R.string.wildcard_help_escape,
)

/** Small "?" button that opens the prompt wildcard syntax (utils/Wildcards). */
@Composable
fun WildcardHelpButton(modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = modifier.size(32.dp)) {
        Icon(
            Icons.AutoMirrored.Outlined.HelpOutline,
            contentDescription = stringResource(R.string.wildcard_help_title),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.wildcard_help_title)) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    wildcardExamples.forEach { (example, meaning) ->
                        Column {
                            Text(example, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                            Text(
                                stringResource(meaning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(stringResource(R.string.wildcard_help_footer), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.close)) } },
        )
    }
}
