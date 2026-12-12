
package com.example.petstore.auth.oauth

import com.example.petstore.auth.CredentialEnvironment

/**
 * Authenticator for the `adoptionClientAuth` security scheme.
 */
class AdoptionClientAuthClientCredentialsAuthenticator : OAuth2ClientCredentialsAuthenticator {
    /**
     * Creates an authenticator for the `adoptionClientAuth` security scheme.
     *
     * @param host the base URL of the API
     * @param clientId the clientId credential; left out, it is read once from `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_ID` (an empty value counts as unset)
     * @param clientSecret the clientSecret credential; left out, it is read once from `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_SECRET` (an empty value counts as unset)
     * @throws IllegalArgumentException if a credential is neither passed nor set in its variable
     */
    @Suppress("ktlint:standard:max-line-length")
    constructor(
        host: String,
        clientId: String? = null,
        clientSecret: String? = null,
    ) : super(
        host,
        CredentialEnvironment.require(clientId, "SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_ID", "clientId"),
        CredentialEnvironment.require(clientSecret, "SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_SECRET", "clientSecret"),
        "https://auth.example.com/oauth/token",
        listOf("adoptions:read"),
    )
}
