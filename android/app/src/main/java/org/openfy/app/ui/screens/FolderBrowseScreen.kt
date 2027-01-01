package org.openfy.app.ui.screens

import uniffi.openfy_ffi.Track
import java.io.File

// Keep the full parent path to distinguish equally named folders on different volumes.
internal fun tracksByFolder(tracks: List<Track>) = tracks.groupBy { File(it.path).parent.orEmpty() }
