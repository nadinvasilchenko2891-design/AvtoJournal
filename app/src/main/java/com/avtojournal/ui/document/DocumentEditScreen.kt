package com.avtojournal.ui.document

import androidx.compose.foundation.layout.consumeWindowInsets
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import com.avtojournal.ui.kit.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.avtojournal.ui.kit.OutlinedButton
import com.avtojournal.ui.kit.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.avtojournal.data.CarDocument
import com.avtojournal.data.Attachment
import com.avtojournal.data.AttachmentStorage
import com.avtojournal.ui.AttachmentDialog
import com.avtojournal.ui.AttachmentRow
import com.avtojournal.ui.openAttachment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.filled.AttachFile
import com.avtojournal.data.CarRepository
import com.avtojournal.data.DocumentPhoto
import com.avtojournal.data.DocumentTypes
import com.avtojournal.data.PhotoStorage
import com.avtojournal.data.newId
import com.avtojournal.data.now
import com.avtojournal.ui.ConfirmDialog
import com.avtojournal.ui.DateTimeRow
import com.avtojournal.ui.PhotoThumb
import com.avtojournal.ui.PhotoViewerDialog
import com.avtojournal.ui.SectionTitle
import com.avtojournal.ui.appViewModel
import com.avtojournal.ui.parseInt
import kotlinx.coroutines.launch

class DocumentEditViewModel(
    private val repo: CarRepository,
    private val photoStorage: PhotoStorage,
    val files: AttachmentStorage,
    private val vehicleId: String,
    private val documentId: String?,
) : ViewModel() {
    var type by mutableStateOf(DocumentTypes.first())
    var title by mutableStateOf("")
    var number by mutableStateOf("")
    var hasIssue by mutableStateOf(false)
    var issueDate by mutableStateOf(now())
    var hasExpiry by mutableStateOf(true)
    var expiryDate by mutableStateOf(now() + 365L * 24 * 3600 * 1000)
    var notifyDays by mutableStateOf("14")
    var notes by mutableStateOf("")
    var loaded by mutableStateOf(documentId == null)
        private set
    var importing by mutableIntStateOf(0)
        private set

    val photos = mutableStateListOf<DocumentPhoto>()
    private var originalPhotos: List<DocumentPhoto> = emptyList()
    val attachments = mutableStateListOf<Attachment>()
    private var originalAttachments: List<Attachment> = emptyList()
    var justAdded by mutableStateOf<Attachment?>(null)
    private var original: CarDocument? = null
    private val id = documentId ?: newId()

    init {
        if (documentId != null) viewModelScope.launch {
            repo.getDocument(documentId)?.let { d ->
                original = d
                type = d.type; title = d.title; number = d.number
                hasIssue = d.issueDate != null; issueDate = d.issueDate ?: now()
                hasExpiry = d.expiryDate != null; expiryDate = d.expiryDate ?: expiryDate
                notifyDays = d.notifyDays.toString(); notes = d.notes
                originalPhotos = repo.getDocumentPhotos(documentId)
                photos.addAll(originalPhotos)
                originalAttachments = repo.getAttachments(documentId)
                attachments.addAll(originalAttachments)
            }
            initial = snapshot()
            loaded = true
        }
    }

    /** Меняли ли что-то с открытия (V41): новое поле — добавить сюда. */
    private fun snapshot(): List<Any?> = listOf(
        type, title, number, hasIssue, if (hasIssue) issueDate else 0, hasExpiry, if (hasExpiry) expiryDate else 0, notifyDays, notes, photos.toList(), attachments.toList(),
    )
    private var initial by mutableStateOf<List<Any?>>(snapshot())
    private var finished by mutableStateOf(false)
    val dirty: Boolean get() = loaded && !finished && (importing > 0 || snapshot() != initial)

    /** «Не сохранять»: только что снятое не нужно. */
    fun discard() {
        finished = true
        photos.filter { p -> originalPhotos.none { it.id == p.id } }.forEach { photoStorage.delete(it.fileName) }
        attachments.filter { a -> originalAttachments.none { it.id == a.id } }.forEach { files.delete(it.fileName) }
    }

    fun addPhotos(uris: List<Uri>) = viewModelScope.launch {
        importing += uris.size
        for (u in uris) {
            photoStorage.importFromUri(u)?.let { photos.add(DocumentPhoto(documentId = id, fileName = it)) }
            importing--
        }
    }

    fun removePhoto(p: DocumentPhoto) {
        photos.remove(p)
        if (originalPhotos.none { it.id == p.id }) photoStorage.delete(p.fileName)
    }

    fun file(p: DocumentPhoto) = photoStorage.file(p.fileName)

    fun addFiles(uris: List<Uri>) = viewModelScope.launch {
        importing += uris.size
        var last: Attachment? = null
        for (u in uris) {
            files.importFromUri(u, id)?.let { attachments.add(it); last = it }
            importing--
        }
        if (uris.size == 1) justAdded = last
    }

    fun saveAttachment(a: Attachment) {
        val i = attachments.indexOfFirst { it.id == a.id }
        if (i >= 0) attachments[i] = a
    }

    fun removeAttachment(a: Attachment) {
        attachments.removeAll { it.id == a.id }
        if (originalAttachments.none { it.id == a.id }) files.delete(a.fileName)
    }

    private var saving = false
    fun save(onDone: () -> Unit) = viewModelScope.launch {
        if (saving) return@launch
        saving = true
        val base = original ?: CarDocument(id = id, vehicleId = vehicleId, type = type)
        val doc = base.copy(
            type = type,
            title = title.trim(),
            number = number.trim(),
            issueDate = if (hasIssue) issueDate else null,
            expiryDate = if (hasExpiry) expiryDate else null,
            notifyDays = parseInt(notifyDays) ?: 14,
            notes = notes.trim(),
        )
        val added = photos.filter { p -> originalPhotos.none { it.id == p.id } }
        val removed = originalPhotos.filter { p -> photos.none { it.id == p.id } }
        val removedAtt = originalAttachments.filter { a -> attachments.none { it.id == a.id } }
        repo.saveDocument(doc, added, removed, attachments.toList(), removedAtt)
        finished = true
        onDone()
    }

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        if (documentId != null) repo.deleteDocument(documentId)
        onDone()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DocumentEditScreen(vehicleId: String, documentId: String?, onDone: () -> Unit) {
    val buzz = com.avtojournal.ui.kit.rememberSavedBuzz()
    val vm = appViewModel { DocumentEditViewModel(it.repository, it.photos, it.files, vehicleId, documentId) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var editFile by remember { mutableStateOf<Attachment?>(null) }
    var removePhoto by remember { mutableStateOf<DocumentPhoto?>(null) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.addFiles(uris)
    }
    androidx.compose.runtime.LaunchedEffect(vm.justAdded) { vm.justAdded?.let { editFile = it; vm.justAdded = null } }
    val photosStorage = com.avtojournal.ui.LocalAppContainer.current.photos
    var confirmDelete by remember { mutableStateOf(false) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }

    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = cameraUri
        if (ok && u != null) vm.addPhotos(listOf(Uri.parse(u)))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isNotEmpty()) vm.addPhotos(uris)
    }

    var askLeave by remember { mutableStateOf(false) }
    val dirty by remember(vm) { androidx.compose.runtime.derivedStateOf { vm.dirty } }
    androidx.activity.compose.BackHandler(enabled = dirty) { askLeave = true }
    if (askLeave) com.avtojournal.ui.LeaveDialog(
        title = if (documentId == null) "Сохранить документ?" else "Сохранить изменения?",
        what = listOfNotNull(vm.title.ifBlank { vm.type }, vm.photos.size.takeIf { it > 0 }?.let { "$it фото" }).joinToString(" · "),
        canSave = vm.loaded && vm.importing == 0,
        onSave = { askLeave = false; vm.save { buzz(); onDone() } }, onStay = { askLeave = false },
        onDiscard = { askLeave = false; vm.discard(); onDone() },
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (documentId == null) "Новый документ" else "Документ") },
                navigationIcon = { IconButton(onClick = { if (vm.dirty) askLeave = true else onDone() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    if (documentId != null) {
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Удалить") }
                    }
                },
            )
        },
        bottomBar = { com.avtojournal.ui.SaveBar("Сохранить документ", vm.loaded && vm.importing == 0) { vm.save { buzz(); onDone() } } },
    ) { padding ->
        if (!vm.loaded) return@Scaffold
        Column(
            Modifier.padding(padding).consumeWindowInsets(padding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            SectionTitle("Тип документа")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DocumentTypes.forEach { t ->
                    FilterChip(selected = vm.type == t, onClick = { vm.type = t }, label = { Text(t) })
                }
            }
            SectionTitle("Данные")
            OutlinedTextField(
                vm.title, { vm.title = it }, label = { Text("Название (необязательно)") },
                placeholder = { Text("ОСАГО — страховая «…»") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                vm.number, { vm.number = it }, label = { Text("Номер / серия") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.hasIssue = !vm.hasIssue }) {
                Checkbox(vm.hasIssue, { vm.hasIssue = it })
                Text("Дата выдачи")
            }
            if (vm.hasIssue) DateTimeRow(vm.issueDate, { vm.issueDate = it }, showTime = false)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.hasExpiry = !vm.hasExpiry }) {
                Checkbox(vm.hasExpiry, { vm.hasExpiry = it })
                Text("Действует до")
            }
            if (vm.hasExpiry) {
                DateTimeRow(vm.expiryDate, { vm.expiryDate = it }, showTime = false)
                OutlinedTextField(
                    vm.notifyDays, { vm.notifyDays = it.filter(Char::isDigit).take(3) },
                    label = { Text("Напомнить заранее за") }, suffix = { Text("дней") },
                    singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }

            SectionTitle("Фото и файлы документа")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                OutlinedButton(onClick = {
                    val u = photosStorage.newCameraUri()
                    cameraUri = u.toString()
                    camera.launch(u)
                }) {
                    Icon(Icons.Filled.CameraAlt, null, Modifier.size(18.dp))
                    Text("  Камера")
                }
                OutlinedButton(onClick = {
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp))
                    Text("  Галерея")
                }
                OutlinedButton(onClick = { filePicker.launch(arrayOf("*/*")) }) {
                    Icon(Icons.Filled.AttachFile, null, Modifier.size(18.dp))
                    Text("  Файл")
                }
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                vm.photos.forEachIndexed { i, p ->
                    PhotoThumb(vm.file(p), 100.dp, onClick = { viewerIndex = i }, onRemove = { removePhoto = p })
                }
                repeat(vm.importing) {
                    Box(Modifier.size(100.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            }
            vm.attachments.forEach { a ->
                AttachmentRow(a, onClick = { editFile = a }, onOpen = { openAttachment(ctx, vm.files, a) })
            }

            SectionTitle("Заметки")
            OutlinedTextField(
                vm.notes, { vm.notes = it }, label = { Text("Телефон страховой, условия…") },
                minLines = 3, modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Фото документов хранятся только на этом телефоне и в ваших резервных копиях.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Удалить документ?",
            text = "Документ, его фото и файлы будут удалены.",
            onConfirm = { vm.delete(onDone) },
            onDismiss = { confirmDelete = false },
        )
    }
    viewerIndex?.let { idx ->
        PhotoViewerDialog(vm.photos.map { vm.file(it) }, idx) { viewerIndex = null }
    }
    removePhoto?.let { p ->
        ConfirmDialog(title = "Удалить фото?", text = "Фото будет убрано из документа.", onConfirm = { vm.removePhoto(p) }, onDismiss = { removePhoto = null })
    }
    editFile?.let { a ->
        AttachmentDialog(
            initial = a, storage = vm.files, descriptionLabel = "Что это за файл",
            onSave = { vm.saveAttachment(it); editFile = null },
            onDelete = { vm.removeAttachment(a); editFile = null },
            onDismiss = { editFile = null },
        )
    }
}
