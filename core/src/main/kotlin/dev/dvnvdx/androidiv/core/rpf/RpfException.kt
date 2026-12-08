package dev.dvnvdx.androidiv.core.rpf

/** Raised when an RPF archive is malformed or uses an unsupported feature. */
class RpfException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Raised when the archive needs key material that has not been imported. */
class RpfKeyException(message: String) : Exception(message)
