package com.stocknews.auth;

/** The person a valid access token names: their account id and whether they are an admin. */
public record AuthenticatedUser(long accountId, boolean isAdmin) {
}
