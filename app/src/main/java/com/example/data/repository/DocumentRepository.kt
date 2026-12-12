package com.example.data.repository

import com.example.data.local.DocumentDao
import com.example.data.local.DocumentEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class DocumentRepository(private val documentDao: DocumentDao) {
    val allDocuments: Flow<List<DocumentEntity>> = documentDao.getAllDocuments()

    fun searchDocuments(query: String): Flow<List<DocumentEntity>> {
        return if (query.isBlank()) allDocuments else documentDao.searchDocuments(query.trim())
    }

    suspend fun getById(id: Long): DocumentEntity? = documentDao.getDocumentById(id)

    suspend fun saveDocument(document: DocumentEntity): Long {
        return documentDao.insertDocument(document)
    }

    suspend fun renameDocument(document: DocumentEntity, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isNotEmpty()) {
            documentDao.updateDocument(
                document.copy(title = trimmed, updatedAt = System.currentTimeMillis())
            )
        }
    }

    suspend fun deleteDocument(document: DocumentEntity) {
        documentDao.deleteDocumentById(document.id)
        withContext(Dispatchers.IO) {
            runCatching { File(document.pdfPath).delete() }
            runCatching { File(document.thumbnailPath).delete() }
        }
    }
}
