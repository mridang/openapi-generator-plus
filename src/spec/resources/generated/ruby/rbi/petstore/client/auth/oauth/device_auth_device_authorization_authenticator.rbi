# typed: true

module Petstore::Client
  module Auth
    module OAuth
      class DeviceAuthDeviceAuthorizationAuthenticator < OAuth2DeviceAuthorizationAuthenticator
        sig { params(host: String, client_id: T.nilable(String), env: T.untyped).void }
        def initialize(host, client_id = T.unsafe(nil), env: T.unsafe(nil)); end
      end
    end
  end
end
