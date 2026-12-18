package com.aitravel.backend.note;

public class NoteNotFoundException extends RuntimeException {

	public NoteNotFoundException(String message) {
		super(message);
	}
}
