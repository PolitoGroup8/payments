package it.polito.wa2.group8.payments.db.entity

import jakarta.persistence.Column
import jakarta.persistence.Id
import jakarta.persistence.MappedSuperclass
import org.hibernate.annotations.Generated
import org.hibernate.generator.EventType
import java.util.UUID

@MappedSuperclass
abstract class EntityI {
    @Id
    @Generated(event = [EventType.INSERT])
    @Column(name = "id", updatable = false)
    lateinit var id: UUID
}