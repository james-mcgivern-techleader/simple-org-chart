package com.jm.simpleorgchart.importworkflow;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

public interface ImportPreviewSession<P extends ImportPreviewState> {

	<T> Optional<T> withCurrentPreview(UUID actorId, UUID expectedId, Function<P, T> operation);

	boolean replacePreviewIfCurrent(UUID actorId, P expected, P replacement);
}
