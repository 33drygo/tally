package dev.drygo.tally.api;

// Unchecked on purpose: the streams are backed by byte arrays and cannot fail for ordinary I/O
// reasons, so anything thrown here is a malformed packet.
public class TallyProtocolException extends RuntimeException {
	public TallyProtocolException(String message) {
		super(message);
	}

	public TallyProtocolException(String message, Throwable cause) {
		super(message, cause);
	}
}
