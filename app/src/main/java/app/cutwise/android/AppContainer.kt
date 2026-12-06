package app.cutwise.android

import android.content.Context
import app.cutwise.android.core.database.CutWiseDatabase
import app.cutwise.android.core.database.CutWiseRepository
import app.cutwise.android.core.pdf.WorkshopPdfGenerator
import app.cutwise.android.core.preferences.WorkshopPreferencesRepository
import app.cutwise.android.core.solver.CutWiseOptimizer

/**
 * Lean, F-Droid-clean manual dependency injection container.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: CutWiseDatabase by lazy { CutWiseDatabase.getInstance(appContext) }
    val repository: CutWiseRepository by lazy { CutWiseRepository(database.cutWiseDao()) }
    val preferences: WorkshopPreferencesRepository by lazy { WorkshopPreferencesRepository(appContext) }
    val optimizer: CutWiseOptimizer by lazy { CutWiseOptimizer() }
    val pdfGenerator: WorkshopPdfGenerator by lazy { WorkshopPdfGenerator() }
}
