package com.Digi_Med.Hospital.Management.dtos;

/** Successful sign-in: a bearer token plus who signed in. Failures return 401 instead. */
public record LoginResponse(String accessToken, String tokenType, long expiresIn, UserDtos.UserSummary user) {
}
