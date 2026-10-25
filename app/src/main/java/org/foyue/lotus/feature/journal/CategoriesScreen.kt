package org.foyue.lotus.feature.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.data.Category
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.CategoryColor
import org.foyue.lotus.ui.theme.Lotus

class CategoriesViewModel(private val c: AppContainer) : ViewModel() {
    val categories: StateFlow<List<Category>> = c.agenda.categories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun add(name: String, color: String) {
        if (name.isBlank()) return
        viewModelScope.launch { c.agenda.addCategory(name, color) }
    }

    fun save(category: Category) {
        if (category.name.isBlank()) return
        viewModelScope.launch { c.agenda.saveCategory(category) }
    }

    fun delete(id: String) {
        viewModelScope.launch { c.agenda.deleteCategory(id) }
    }
}

/** The user's categories: rename, recolour, add, remove. Records of a removed category become 未分類. */
@Composable
fun CategoriesScreen(onBack: () -> Unit) {
    val vm = lotusViewModel { CategoriesViewModel(it) }
    val categories by vm.categories.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Category?>(null) }
    var adding by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.journal_categories), onBack = onBack) {
            TextButton(onClick = { adding = true }) {
                Icon(LotusIcons.Plus, null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.category_add), modifier = Modifier.padding(start = 4.dp))
            }
        }
        Hairline()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(categories, key = { it.id }) { c ->
                CategoryRow(c.name, CategoryColor.of(c.color).color) { editing = c }
            }
            item(key = "none") {
                CategoryRow(stringResource(R.string.category_none), CategoryColor.Uncategorized.color, onClick = null)
            }
            item(key = "hint") {
                Text(
                    stringResource(R.string.category_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }

    editing?.let { c ->
        CategoryDialog(
            initialName = c.name,
            initialColor = c.color,
            onSave = { name, color -> vm.save(c.copy(name = name, color = color)); editing = null },
            onDelete = { vm.delete(c.id); editing = null },
            onDismiss = { editing = null },
        )
    }
    if (adding) {
        val used = categories.map { it.color }.toSet()
        CategoryDialog(
            initialName = "",
            initialColor = (CategoryColor.entries.firstOrNull { it.key !in used } ?: CategoryColor.Teal).key,
            onSave = { name, color -> vm.add(name, color); adding = false },
            onDelete = null,
            onDismiss = { adding = false },
        )
    }
}

@Composable
private fun CategoryRow(name: String, color: Color, onClick: (() -> Unit)?) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(16.dp))
            Text(name, style = MaterialTheme.typography.bodyLarge, color = if (onClick != null) Lotus.colors.ink else Lotus.colors.inkSoft)
        }
        Hairline(Modifier.padding(start = 46.dp))
    }
}

@Composable
private fun CategoryDialog(
    initialName: String,
    initialColor: String,
    onSave: (String, String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var color by remember { mutableStateOf(initialColor) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (onDelete == null) R.string.category_add else R.string.category_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(12) },
                    label = { Text(stringResource(R.string.category_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ColorGrid(color) { color = it }
                if (onDelete != null) {
                    Text(
                        stringResource(if (confirmDelete) R.string.category_delete_confirm else R.string.category_delete),
                        style = MaterialTheme.typography.labelLarge,
                        color = Lotus.colors.fault,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { if (confirmDelete) onDelete() else confirmDelete = true }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim(), color) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.item_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.journal_cancel)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorGrid(selected: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CategoryColor.entries.forEach { c ->
            val label = stringResource(R.string.category_color, c.ordinal + 1)
            Box(
                Modifier
                    .size(44.dp)
                    .selectable(selected = c.key == selected, role = Role.RadioButton) { onPick(c.key) }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(c.color)
                        .then(if (c.key == selected) Modifier.border(3.dp, Lotus.colors.paper, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    if (c.key == selected) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/** Categories as chips with their colour, plus 未分類; for the editors. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryPicker(categories: List<Category>, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.forEach { c -> CategoryChip(c.name, CategoryColor.of(c.color).color, c.id == selected) { onSelect(c.id) } }
        CategoryChip(stringResource(R.string.category_none), CategoryColor.Uncategorized.color, selected == null || categories.none { it.id == selected }) { onSelect(null) }
    }
}

@Composable
private fun CategoryChip(name: String, color: Color, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(if (selected) Lotus.colors.accentSoft else Color.Transparent)
            .border(1.dp, if (selected) Lotus.colors.accent else Lotus.colors.hairline, CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
    }
}
