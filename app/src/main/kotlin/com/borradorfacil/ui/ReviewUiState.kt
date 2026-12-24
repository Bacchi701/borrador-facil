package com.borradorfacil.ui

import com.borradorfacil.core.ReviewSession

enum class MediaAccess { DENIED, PARTIAL, FULL }

enum class Screen { REVIEW, MARKED }

data class ReviewUiState(
    val access: MediaAccess = MediaAccess.DENIED,
    val loading: Boolean = true,
    val screen: Screen = Screen.REVIEW,
    val session: ReviewSession = ReviewSession(),
    /** Hay un borrado en curso: esperando al diálogo del sistema. */
    val trashing: Boolean = false,
    /** Bytes enviados a la papelera en el último borrado; null si no hay nada que anunciar. */
    val lastTrashedBytes: Long? = null,
    /** No se pudo leer la galería o pedir el borrado. */
    val failed: Boolean = false,
)
