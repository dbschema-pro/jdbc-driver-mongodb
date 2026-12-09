package com.wisecoders.jdbc.mongodb.structure

import org.assertj.core.api.WithAssertions
import org.bson.Document
import org.junit.jupiter.api.Test

class MetaReferenceTest : WithAssertions {

    private val database = MetaDatabase("any_db")

    @Test
    fun `the references of one field to two collections have different names`() {
        val field: MetaField = scannedField(collectionName = "orders", fieldName = "party_id")

        val toCustomers: MetaReference = field.createReferenceTo(collection("customers"))
        val toSuppliers: MetaReference = field.createReferenceTo(collection("suppliers"))

        assertThat(toCustomers.name).isNotEqualTo(toSuppliers.name)
    }

    @Test
    fun `the references of two fields to one collection have different names`() {
        val orders: MetaCollection = collection("orders")
        orders.scanDocument(Document("customer_id", 1).append("customerRef", 1), sortFields = false, level = 0)
        val customers: MetaCollection = collection("customers")

        val byId: MetaReference = orders.findFieldByPath("customer_id")!!.createReferenceTo(customers)
        val byRef: MetaReference = orders.findFieldByPath("customerRef")!!.createReferenceTo(customers)

        assertThat(byId.name).isNotEqualTo(byRef.name)
    }

    @Test
    fun `a field references each collection once, however often a reference to it is found`() {
        val field: MetaField = scannedField(collectionName = "orders", fieldName = "customer_id")
        val customers: MetaCollection = collection("customers")

        field.createReferenceTo(customers)
        field.createReferenceTo(customers)

        assertThat(field.references).hasSize(1)
    }

    private fun scannedField(
        collectionName: String,
        fieldName: String,
    ): MetaField {
        val collection: MetaCollection = collection(collectionName)
        collection.scanDocument(Document(fieldName, 1), sortFields = false, level = 0)
        return collection.findFieldByPath(fieldName)!!
    }

    private fun collection(name: String): MetaCollection = database.createMetaCollection(name, isVirtual = false)
}
