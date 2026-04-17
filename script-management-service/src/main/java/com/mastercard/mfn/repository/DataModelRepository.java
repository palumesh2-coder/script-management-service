package com.mastercard.mfn.repository;

import com.mastercard.mfn.model.DataModelEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface DataModelRepository
    extends JpaRepository<DataModelEntity, UUID>, JpaSpecificationExecutor<DataModelEntity> {}
