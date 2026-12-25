# typed: true

module Petstore::Client
  module Auth
    class InternalApiKeyAuthenticator < ApiKeyAuthenticator
      sig do
        params(
          host: String,
          api_key: T.nilable(String),
          api_key_provider: T.nilable(T.proc.returns(String)),
          env: T.untyped
        ).void
      end
      def initialize(host, api_key = T.unsafe(nil), api_key_provider: T.unsafe(nil), env: T.unsafe(nil)); end
    end
  end
end
