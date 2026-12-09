package com.spotineil.feature.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation

/**
 * Asks for the 4-digit code of party mode. [onSubmit] returns true when the code is accepted; the
 * dialog stays open with "Wrong passcode" until then.
 */
@Composable
fun PasscodeDialog(
    message: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Boolean,
) {
    var code by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_party_mode)) },
        text = {
            Column {
                Text(message)
                OutlinedTextField(
                    value = code,
                    onValueChange = { value ->
                        code = value.filter { it.isDigit() }.take(4)
                        wrong = false
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.player_party_code_hint)) },
                    isError = wrong,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                )
                if (wrong) {
                    Text(
                        stringResource(R.string.player_party_wrong_code),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (!onSubmit(code)) wrong = true },
                enabled = code.length == 4,
            ) { Text(stringResource(R.string.player_party_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_party_cancel)) }
        },
    )
}
