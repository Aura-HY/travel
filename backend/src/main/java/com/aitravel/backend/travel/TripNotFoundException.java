package com.aitravel.backend.travel;

public class TripNotFoundException extends RuntimeException {

	public TripNotFoundException(String message) {
		super(message);
	}
}
