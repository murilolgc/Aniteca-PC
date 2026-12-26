package app.aniteca.desktop

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.midiahub.Suggest

/** Mostra o resto do nome sugerido em cinza, logo depois do que foi digitado. */
private class Ghost(private val ghost: String, private val color: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val out = buildAnnotatedString { append(text); if (ghost.isNotEmpty()) withStyle(SpanStyle(color = color)) { append(ghost) } }
        return TransformedText(out, object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = offset
            override fun transformedToOriginal(offset: Int) = minOf(offset, text.length)
        })
    }
}

/** Campo de pesquisa com completar automático (igual ao celular): "✓ Aceitar" escreve o nome inteiro. */
@Composable fun AutoCompleteField(value: String, onValueChange: (String) -> Unit, pool: List<String>, modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null, placeholder: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, onSearch: () -> Unit = {}) {
    val sug = remember(value, pool) { Suggest.complete(value, pool) }
    val ghost = sug?.substring(value.length).orEmpty()
    val ghostColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    val transform = remember(ghost, ghostColor) { Ghost(ghost, ghostColor) }
    OutlinedTextField(value, onValueChange, modifier, label = label, placeholder = placeholder, singleLine = true, visualTransformation = transform,
        trailingIcon = if (sug == null && trailing == null) null else ({
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (sug != null) TextButton({ onValueChange(sug) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("✓ Aceitar", maxLines = 1) }
                trailing?.invoke()
            } }),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { onSearch() }))
}
