package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.local.DocumentEntity
import com.example.scanner.DocumentProcessor
import com.example.ui.components.BottomNavTab
import com.example.ui.components.FloatingPillBottomNavBar
import com.example.ui.components.SageAtmosphericBackground
import com.example.ui.screens.DocumentReviewScreen
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PdfViewerScreen
import com.example.ui.screens.ScannerCameraScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.BScannerTheme
import com.example.ui.theme.DeepEvergreen
import com.example.viewmodel.BScannerViewModel
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val FILES = "files"
    const val TOOLS = "tools"
    const val SETTINGS = "settings"
    const val SCANNER = "scanner"
    const val REVIEW = "review"
    const val PDF_VIEWER = "pdf_viewer/{docId}"
    fun pdfViewer(docId: Long) = "pdf_viewer/$docId"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DocumentProcessor.ensureOpenCv()
        enableEdgeToEdge()
        setContent {
            BScannerTheme {
                BScannerApp()
            }
        }
    }
}

@Composable
fun BScannerApp(viewModel: BScannerViewModel = viewModel()) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.HOME

    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val allDocuments by viewModel.allDocuments.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var appendImportToSession by remember { mutableStateOf(false) }

    val photoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importPickedUris(
                uris = uris,
                appendToSession = appendImportToSession
            ) {
                if (navController.currentDestination?.route != Routes.REVIEW) {
                    navController.navigate(Routes.REVIEW) {
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    fun launchPhotoImport(append: Boolean = false) {
        appendImportToSession = append
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    LaunchedEffect(session.errorMessage, session.toastMessage) {
        val msg = session.errorMessage ?: session.toastMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    val showBottomNav = currentRoute in setOf(
        Routes.HOME,
        Routes.FILES,
        Routes.TOOLS,
        Routes.SETTINGS
    )

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                modifier = Modifier.fillMaxSize()
            ) {
                composable(Routes.HOME) {
                    SageAtmosphericBackground {
                        HomeScreen(
                            documents = documents,
                            searchQuery = searchQuery,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onOpenCameraScan = {
                                viewModel.clearSession()
                                navController.navigate(Routes.SCANNER)
                            },
                            onImportPhotos = { launchPhotoImport(append = false) },
                            onOpenTools = {
                                navController.navigate(Routes.TOOLS) { launchSingleTop = true }
                            },
                            onOpenFiles = {
                                navController.navigate(Routes.FILES) { launchSingleTop = true }
                            },
                            onOpenSettings = {
                                navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                            },
                            onOpenDocument = { doc ->
                                navController.navigate(Routes.pdfViewer(doc.id))
                            }
                        )
                    }
                }

                composable(Routes.FILES) {
                    SageAtmosphericBackground {
                        FilesScreen(
                            documents = documents,
                            searchQuery = searchQuery,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onBack = { navController.popBackStack() },
                            onOpenCameraScan = {
                                viewModel.clearSession()
                                navController.navigate(Routes.SCANNER)
                            },
                            onImportPhotos = { launchPhotoImport(append = false) },
                            onOpenDocument = { doc ->
                                navController.navigate(Routes.pdfViewer(doc.id))
                            },
                            onShareDocument = viewModel::shareDocument,
                            onRenameDocument = viewModel::renameDocument,
                            onDeleteDocument = viewModel::deleteDocument
                        )
                    }
                }

                composable(Routes.TOOLS) {
                    SageAtmosphericBackground {
                        ToolsScreen(
                            documents = allDocuments,
                            onBack = { navController.popBackStack() },
                            onOpenCameraScan = {
                                viewModel.clearSession()
                                navController.navigate(Routes.SCANNER)
                            },
                            onImportPhotos = { launchPhotoImport(append = false) },
                            onOpenFiles = {
                                navController.navigate(Routes.FILES) { launchSingleTop = true }
                            },
                            onOpenSettings = {
                                navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                            }
                        )
                    }
                }

                composable(Routes.SETTINGS) {
                    SageAtmosphericBackground {
                        SettingsScreen(
                            settings = settings,
                            documents = allDocuments,
                            onBack = { navController.popBackStack() },
                            onToggleAutoCrop = viewModel::setAutoCropStraighten,
                            onToggleAutoEnhance = viewModel::setAutoEnhanceClarity,
                            onToggleAutoSharpen = viewModel::setAutoSharpenText,
                            onSelectDefaultFilter = viewModel::setDefaultFilter,
                            onToggleHighQualityPdf = viewModel::setHighQualityPdf
                        )
                    }
                }

                composable(Routes.SCANNER) {
                    ScannerCameraScreen(
                        sessionPages = session.pages,
                        isProcessing = session.isProcessing,
                        onBack = { navController.popBackStack() },
                        onPhotoCaptured = { file ->
                            viewModel.processCapturedPhoto(file, appendToSession = true) {
                                navController.navigate(Routes.REVIEW) {
                                    launchSingleTop = true
                                }
                            }
                        },
                        onImportPhotos = {
                            launchPhotoImport(append = session.pages.isNotEmpty())
                        },
                        onOpenReview = {
                            navController.navigate(Routes.REVIEW) {
                                launchSingleTop = true
                            }
                        }
                    )
                }

                composable(Routes.REVIEW) {
                    DocumentReviewScreen(
                        session = session,
                        onBack = {
                            navController.popBackStack()
                        },
                        onSelectPage = viewModel::selectPage,
                        onApplyFilter = viewModel::applyFilter,
                        onToggleCompare = viewModel::toggleCompareOriginal,
                        onToggleSharpen = viewModel::toggleCurrentPageSharpen,
                        onAutoDetectQuad = viewModel::autoDetectCurrentQuad,
                        onRotatePage = viewModel::rotateCurrentPage,
                        onToggleCropMode = viewModel::setCropAdjustMode,
                        onConfirmCropQuad = viewModel::applyCustomCropQuad,
                        onDeleteCurrentPage = {
                            viewModel.deleteCurrentPage()
                            if (viewModel.session.value.pages.isEmpty()) {
                                navController.popBackStack()
                            }
                        },
                        onRetakeOrAddCamera = {
                            navController.navigate(Routes.SCANNER) {
                                launchSingleTop = true
                            }
                        },
                        onSavePdf = { title, saveToDownloads ->
                            viewModel.saveSessionAsPdf(title, saveToDownloads) { savedDoc ->
                                navController.navigate(Routes.pdfViewer(savedDoc.id)) {
                                    popUpTo(Routes.HOME)
                                }
                            }
                        }
                    )
                }

                composable(
                    route = Routes.PDF_VIEWER,
                    arguments = listOf(navArgument("docId") { type = NavType.LongType })
                ) { entry ->
                    val docId = entry.arguments?.getLong("docId") ?: 0L
                    val matched: DocumentEntity? = allDocuments.firstOrNull { it.id == docId }
                    if (matched != null) {
                        PdfViewerScreen(
                            document = matched,
                            onBack = { navController.popBackStack() },
                            onShare = { viewModel.shareDocument(matched) },
                            onSaveToDownloads = {
                                viewModel.saveDocumentToDownloads(matched) { ok ->
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(
                                            if (ok) "Saved to Downloads/BScanner" else "Could not save copy"
                                        )
                                    }
                                }
                            }
                        )
                    } else {
                        SageAtmosphericBackground {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = Color.White)
                            }
                        }
                    }
                }
            }

            if (showBottomNav) {
                FloatingPillBottomNavBar(
                    currentRoute = currentRoute,
                    onNavigate = { tab: BottomNavTab ->
                        if (currentRoute != tab.route) {
                            navController.navigate(tab.route) {
                                popUpTo(Routes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            if (session.isProcessing && currentRoute != Routes.REVIEW && currentRoute != Routes.SCANNER) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    com.example.ui.components.FrostedGlassCard(
                        cornerRadius = 24.dp,
                        alpha = 0.9f
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(color = DeepEvergreen)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Auto-straightening & sharpening...",
                                style = MaterialTheme.typography.titleMedium.copy(color = DeepEvergreen)
                            )
                        }
                    }
                }
            }
        }
    }
}
