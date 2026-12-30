package com.example.cleannotes.unload

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface UnloadDao {
	@Query("SELECT * FROM unload_meta WHERE id = 1")
	suspend fun getMeta(): UnloadMetaEntity?

	@Upsert
	suspend fun upsertMeta(meta: UnloadMetaEntity)

	@Query("SELECT * FROM unload_session ORDER BY updatedAt DESC, id")
	suspend fun getAllSessions(): List<UnloadSessionEntity>

	@Query("SELECT * FROM unload_session WHERE id = :id")
	suspend fun getSession(id: String): UnloadSessionEntity?

	@Upsert
	suspend fun upsertSession(session: UnloadSessionEntity)

	@Upsert
	suspend fun upsertSessions(sessions: List<UnloadSessionEntity>)

	@Query("DELETE FROM unload_session")
	suspend fun deleteAllSessions()

	@Query("SELECT COUNT(*) FROM unload_session")
	suspend fun countSessions(): Int

	@Query("SELECT COUNT(*) FROM unload_session WHERE dirty = 1")
	suspend fun countDirtySessions(): Int

	@Query("SELECT * FROM unload_thought ORDER BY createdAt DESC, id")
	suspend fun getAllThoughts(): List<UnloadThoughtEntity>

	@Query("SELECT * FROM unload_thought WHERE id = :id")
	suspend fun getThought(id: String): UnloadThoughtEntity?

	@Query("SELECT * FROM unload_thought WHERE operationId = :operationId LIMIT 1")
	suspend fun getThoughtByOperationId(operationId: String): UnloadThoughtEntity?

	@Upsert
	suspend fun upsertThought(thought: UnloadThoughtEntity)

	@Upsert
	suspend fun upsertThoughts(thoughts: List<UnloadThoughtEntity>)

	@Query("DELETE FROM unload_thought WHERE id = :id")
	suspend fun deleteThoughtById(id: String)

	@Query("DELETE FROM unload_thought")
	suspend fun deleteAllThoughts()

	@Query("SELECT COUNT(*) FROM unload_thought")
	suspend fun countThoughts(): Int

	@Query("SELECT COUNT(*) FROM unload_thought WHERE dirty = 1")
	suspend fun countDirtyThoughts(): Int

	@Query("SELECT * FROM unload_analysis ORDER BY createdAt DESC, id")
	suspend fun getAllAnalyses(): List<UnloadAnalysisEntity>

	@Upsert
	suspend fun upsertAnalysis(analysis: UnloadAnalysisEntity)

	@Upsert
	suspend fun upsertAnalyses(analyses: List<UnloadAnalysisEntity>)

	@Query("DELETE FROM unload_analysis")
	suspend fun deleteAllAnalyses()

	@Query("SELECT COUNT(*) FROM unload_analysis")
	suspend fun countAnalyses(): Int

	@Query("SELECT * FROM unload_proposal ORDER BY analysisId, position")
	suspend fun getAllProposals(): List<UnloadProposalEntity>

	@Query("SELECT * FROM unload_proposal WHERE id = :id")
	suspend fun getProposal(id: String): UnloadProposalEntity?

	@Upsert
	suspend fun upsertProposal(proposal: UnloadProposalEntity)

	@Upsert
	suspend fun upsertProposals(proposals: List<UnloadProposalEntity>)

	@Query("DELETE FROM unload_proposal WHERE analysisId = :analysisId")
	suspend fun deleteProposalsForAnalysis(analysisId: String)

	@Query("SELECT COUNT(*) FROM unload_proposal")
	suspend fun countProposals(): Int
}
