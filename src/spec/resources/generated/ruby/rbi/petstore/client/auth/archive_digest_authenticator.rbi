# typed: true

module Petstore::Client
  module Auth
    class ArchiveDigestAuthenticator < DigestAuthenticator
      sig { params(host: String, username: T.nilable(String), password: T.nilable(String), env: T.untyped).void }
      def initialize(host, username = T.unsafe(nil), password = T.unsafe(nil), env: T.unsafe(nil)); end
    end
  end
end
