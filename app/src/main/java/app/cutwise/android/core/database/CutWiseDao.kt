package app.cutwise.android.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class ProjectListSummaryRow(
    val id: Long,
    val name: String,
    val notes: String,
    val unitSystem: String,
    val imperialPrecision: String,
    val currencySymbol: String,
    val taxPercent: Double,
    val createdAt: Long,
    val updatedAt: Long,
    val isArchived: Boolean,
    val isQuickCalc: Boolean,
    val groupCount: Int,
    val totalPartPieces: Int
)

@Dao
interface CutWiseDao {

    // --- Projects ---
    @Query(
        """
        SELECT p.*,
            (SELECT COUNT(*) FROM material_groups mg WHERE mg.projectId = p.id) AS groupCount,
            (SELECT COALESCE(SUM(pi.quantity), 0) FROM part_items pi
                INNER JOIN material_groups mg2 ON pi.materialGroupId = mg2.id
                WHERE mg2.projectId = p.id AND pi.enabled = 1) AS totalPartPieces
        FROM projects p
        WHERE p.isQuickCalc = 0
        ORDER BY p.updatedAt DESC
        """
    )
    fun observeProjectSummaries(): Flow<List<ProjectListSummaryRow>>

    @Query("SELECT * FROM projects WHERE id = :projectId")
    fun observeProject(projectId: Long): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :projectId")
    suspend fun getProjectById(projectId: Long): ProjectEntity?

    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    suspend fun getAllProjectsSnapshot(): List<ProjectEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: ProjectEntity): Long

    @Update
    suspend fun updateProject(project: ProjectEntity)

    @Query("UPDATE projects SET updatedAt = :timestamp WHERE id = :projectId")
    suspend fun touchProject(projectId: Long, timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM projects WHERE id = :projectId")
    suspend fun deleteProjectById(projectId: Long)

    // --- Material Groups ---
    @Query("SELECT * FROM material_groups WHERE projectId = :projectId ORDER BY id ASC")
    fun observeMaterialGroups(projectId: Long): Flow<List<MaterialGroupEntity>>

    @Query("SELECT * FROM material_groups WHERE projectId = :projectId ORDER BY id ASC")
    suspend fun getMaterialGroupsSnapshot(projectId: Long): List<MaterialGroupEntity>

    @Query("SELECT * FROM material_groups WHERE id = :groupId")
    fun observeMaterialGroup(groupId: Long): Flow<MaterialGroupEntity?>

    @Query("SELECT * FROM material_groups WHERE id = :groupId")
    suspend fun getMaterialGroupById(groupId: Long): MaterialGroupEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMaterialGroup(group: MaterialGroupEntity): Long

    @Update
    suspend fun updateMaterialGroup(group: MaterialGroupEntity)

    @Query("UPDATE material_groups SET inputsVersion = inputsVersion + 1 WHERE id = :groupId")
    suspend fun bumpGroupInputsVersion(groupId: Long)

    @Query("DELETE FROM material_groups WHERE id = :groupId")
    suspend fun deleteMaterialGroupById(groupId: Long)

    // --- Parts ---
    @Query("SELECT * FROM part_items WHERE materialGroupId = :groupId ORDER BY id ASC")
    fun observeParts(groupId: Long): Flow<List<PartItemEntity>>

    @Query("SELECT * FROM part_items WHERE materialGroupId = :groupId ORDER BY id ASC")
    suspend fun getPartsSnapshot(groupId: Long): List<PartItemEntity>

    @Query(
        """
        SELECT pi.* FROM part_items pi
        INNER JOIN material_groups mg ON pi.materialGroupId = mg.id
        WHERE mg.projectId = :projectId
        ORDER BY pi.id ASC
        """
    )
    fun observePartsForProject(projectId: Long): Flow<List<PartItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPart(part: PartItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertParts(parts: List<PartItemEntity>)

    @Update
    suspend fun updatePart(part: PartItemEntity)

    @Query("DELETE FROM part_items WHERE id = :partId")
    suspend fun deletePartById(partId: Long)

    // --- Stock ---
    @Query("SELECT * FROM stock_items WHERE materialGroupId = :groupId ORDER BY id ASC")
    fun observeStocks(groupId: Long): Flow<List<StockItemEntity>>

    @Query("SELECT * FROM stock_items WHERE materialGroupId = :groupId ORDER BY id ASC")
    suspend fun getStocksSnapshot(groupId: Long): List<StockItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStock(stock: StockItemEntity): Long

    @Update
    suspend fun updateStock(stock: StockItemEntity)

    @Query("DELETE FROM stock_items WHERE id = :stockId")
    suspend fun deleteStockById(stockId: Long)

    // --- Solutions ---
    @Query("SELECT * FROM solutions WHERE materialGroupId = :groupId")
    fun observeSolution(groupId: Long): Flow<SolutionEntity?>

    @Query("SELECT * FROM solutions WHERE materialGroupId = :groupId")
    suspend fun getSolutionSnapshot(groupId: Long): SolutionEntity?

    @Query(
        """
        SELECT s.* FROM solutions s
        INNER JOIN material_groups mg ON s.materialGroupId = mg.id
        WHERE mg.projectId = :projectId
        """
    )
    fun observeSolutionsForProject(projectId: Long): Flow<List<SolutionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSolution(solution: SolutionEntity)

    @Query("DELETE FROM solutions WHERE materialGroupId = :groupId")
    suspend fun deleteSolution(groupId: Long)

    // --- Offcut Inventory ---
    @Query("SELECT * FROM offcut_inventory WHERE quantity > 0 ORDER BY materialKey ASC, thicknessTicks ASC, createdAt DESC")
    fun observeAllOffcuts(): Flow<List<OffcutInventoryEntity>>

    @Query("SELECT * FROM offcut_inventory WHERE quantity > 0")
    suspend fun getAllOffcutsSnapshot(): List<OffcutInventoryEntity>

    @Query("SELECT * FROM offcut_inventory WHERE id = :offcutId")
    suspend fun getOffcutById(offcutId: Long): OffcutInventoryEntity?

    @Query("SELECT COUNT(*) FROM offcut_inventory")
    suspend fun getTotalOffcutCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOffcut(offcut: OffcutInventoryEntity): Long

    @Update
    suspend fun updateOffcut(offcut: OffcutInventoryEntity)

    @Query("DELETE FROM offcut_inventory WHERE id = :offcutId")
    suspend fun deleteOffcutById(offcutId: Long)
}
