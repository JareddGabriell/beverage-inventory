package app.beverageinventory.repository;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * A test-only entity with no Flyway migration. HibernateSchemaIT checks that
 * Hibernate never creates its table: if it does, Hibernate is generating DDL
 * behind Flyway's back.
 */
@Entity
@Table(name = SchemaProbeEntity.TABLE)
class SchemaProbeEntity {

    static final String TABLE = "hibernate_schema_probe";

    @Id
    private UUID id;

    protected SchemaProbeEntity() {
        // for Hibernate
    }

    UUID getId() {
        return id;
    }
}
