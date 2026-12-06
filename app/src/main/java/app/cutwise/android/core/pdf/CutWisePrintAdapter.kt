package app.cutwise.android.core.pdf

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import app.cutwise.android.core.model.MaterialGroup
import app.cutwise.android.core.model.MaterialGroupSolution
import app.cutwise.android.core.model.PartItem
import app.cutwise.android.core.model.Project
import app.cutwise.android.core.model.ProjectCostSummary
import java.io.FileOutputStream

/**
 * Direct Android PrintManager adapter for Wi-Fi/USB shop printers (zero storage permissions).
 */
class CutWisePrintAdapter(
    private val generator: WorkshopPdfGenerator,
    private val project: Project,
    private val groups: List<MaterialGroup>,
    private val partsByGroup: Map<Long, List<PartItem>>,
    private val solutionsByGroup: Map<Long, MaterialGroupSolution>,
    private val costSummary: ProjectCostSummary,
    private val options: PdfExportOptions
) : PrintDocumentAdapter() {

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val safeName = project.name.replace(Regex("[^a-zA-Z0-9 _-]"), "").ifBlank { "CutWise Plan" }
        val info = PrintDocumentInfo.Builder("$safeName.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onWriteCancelled()
            return
        }
        try {
            FileOutputStream(destination.fileDescriptor).use { out ->
                generator.generateToStream(
                    project = project,
                    groups = groups,
                    partsByGroup = partsByGroup,
                    solutionsByGroup = solutionsByGroup,
                    costSummary = costSummary,
                    options = options,
                    outputStream = out
                )
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message ?: "Failed to render PDF for printing")
        }
    }

    companion object {
        fun launchPrintJob(
            context: Context,
            generator: WorkshopPdfGenerator,
            project: Project,
            groups: List<MaterialGroup>,
            partsByGroup: Map<Long, List<PartItem>>,
            solutionsByGroup: Map<Long, MaterialGroupSolution>,
            costSummary: ProjectCostSummary,
            options: PdfExportOptions
        ) {
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
            val adapter = CutWisePrintAdapter(generator, project, groups, partsByGroup, solutionsByGroup, costSummary, options)
            runCatching {
                printManager.print("CutWise - ${project.name}", adapter, PrintAttributes.Builder().build())
            }
        }
    }
}
