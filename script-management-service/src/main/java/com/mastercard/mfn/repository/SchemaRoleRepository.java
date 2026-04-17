package com.mastercard.mfn.repository;

import com.mastercard.mfn.model.SchemaRoleEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface SchemaRoleRepository
    extends JpaRepository<SchemaRoleEntity, UUID>, JpaSpecificationExecutor<SchemaRoleEntity> {

  Optional<SchemaRoleEntity> findBySchemaNameIgnoreCase(String schemaName);
}
