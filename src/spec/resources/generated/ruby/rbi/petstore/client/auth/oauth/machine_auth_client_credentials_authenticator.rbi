# typed: true

module Petstore::Client
  module Auth
    module OAuth
      class MachineAuthClientCredentialsAuthenticator < OAuth2ClientCredentialsAuthenticator
        METADATA_URL = T.let(T.unsafe(nil), String)

        sig do
          params(
            host: String,
            client_id: T.nilable(String),
            client_secret: T.nilable(String),
            env: T.untyped
          ).void
        end
        def initialize(host, client_id = T.unsafe(nil), client_secret = T.unsafe(nil), env: T.unsafe(nil)); end
      end
    end
  end
end
