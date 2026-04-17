package com.mastercard.mfn.repository;

import com.mastercard.mfn.model.ScriptFileCreationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ScriptFileCreationRepository
    extends JpaRepository<ScriptFileCreationEntity, UUID>,
        JpaSpecificationExecutor<ScriptFileCreationEntity> {

  public Optional<ScriptFileCreationEntity> findByFileNameIgnoreCaseAndIsReleasedFalse(
      String fileName);

  public List<ScriptFileCreationEntity> findByFeatureIdAndSchmAndScriptTypeOrderByCreatedDateAsc(
      String featureId, String schm, String scriptType);

  public Optional<ScriptFileCreationEntity>
      findByFeatureIdAndStoryIdAndSchmAndScriptTypeAndIsReleasedFalse(
          String featureId, String storyId, String schm, String scriptType);

  // 1) featureId only (unreleased)
  List<ScriptFileCreationEntity> findByFeatureIdAndScriptTypeAndIsReleasedFalseOrderByCreatedDateAsc(
      String featureId, String scriptType);

  // 2) schema only (unreleased)
  List<ScriptFileCreationEntity> findBySchmAndScriptTypeAndIsReleasedFalseOrderByCreatedDateAsc(
      String schm, String scriptType);

  // 3) featureId + schema (unreleased)
  List<ScriptFileCreationEntity> findByFeatureIdAndSchmAndScriptTypeAndIsReleasedFalseOrderByCreatedDateAsc(
      String featureId, String schm, String scriptType);

  // 5) storyId only (unreleased)
  List<ScriptFileCreationEntity> findByStoryIdAndScriptTypeAndIsReleasedFalseOrderByCreatedDateAsc(
      String storyId, String scriptType);

  // 6) storyId + schema (unreleased)
  List<ScriptFileCreationEntity> findByStoryIdAndSchmAndScriptTypeAndIsReleasedFalseOrderByCreatedDateAsc(
      String storyId, String schm, String scriptType);

  // 4) featureId + storyId + schema (unreleased) - list form
  List<ScriptFileCreationEntity> findByFeatureIdAndStoryIdAndSchmAndScriptTypeAndIsReleasedFalseOrderByCreatedDateAsc(
      String featureId, String storyId, String schm, String scriptType);
}
