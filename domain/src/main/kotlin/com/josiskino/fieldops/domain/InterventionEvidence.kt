package com.josiskino.fieldops.domain

import java.time.Instant

enum class PhotoSlot { BEFORE, AFTER }

data class InterventionEvidence(
    val beforePhotoId: String? = null,
    val afterPhotoId: String? = null,
    val observations: String = "",
    val signatureId: String? = null,
    val signer: String? = null,
    val signedAt: Instant? = null,
) {
    val photoCount: Int get() = listOfNotNull(beforePhotoId, afterPhotoId).size
}

data class ClientSignature(val signer: String, val png: ByteArray)
