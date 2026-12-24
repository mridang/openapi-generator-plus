# typed: true

module Petstore::Client
  module Auth
    class PetStoreBearerAuthenticator < BearerAuthenticator
      sig do
        params(
          host: String,
          token: T.nilable(String),
          token_provider: T.nilable(T.proc.returns(String)),
          env: T.untyped
        ).void
      end
      def initialize(host, token = T.unsafe(nil), token_provider: T.unsafe(nil), env: T.unsafe(nil)); end
    end
  end
end
