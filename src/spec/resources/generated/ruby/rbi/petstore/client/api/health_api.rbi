# typed: true

module Petstore::Client
  module Api
    class HealthApi < BaseApi
      sig do
        params(
          api_client: T.nilable(::Petstore::Client::ApiClient),
          config: ::Petstore::Client::Configuration,
          authenticator: T.nilable(::Petstore::Client::Auth::Authenticator),
          scheme_authenticators: T::Hash[String, ::Petstore::Client::Auth::Authenticator]
        ).void
      end
      def initialize(api_client = T.unsafe(nil), config = T.unsafe(nil), authenticator = T.unsafe(nil), scheme_authenticators = T.unsafe(nil)); end

      PING_HEALTH_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::PingHealthOptions)).returns(String) }
      def ping_health(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::PingHealthOptions)).returns(::Petstore::Client::ApiResult[String]) }
      def ping_health_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::PingHealthOptions)).returns(::Petstore::Client::ByteStream) }
      def ping_health_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::PingHealthOptions)).returns(::Petstore::Client::BuiltRequest) }
      def ping_health_as_request(options = T.unsafe(nil)); end

      PROBE_HEALTH_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          probe: Models::ProbeHealthProbeParameter,
          options: T.nilable(Options::ProbeHealthOptions)
        ).returns(String)
      end
      def probe_health(probe, options = T.unsafe(nil)); end

      sig do
        params(
          probe: Models::ProbeHealthProbeParameter,
          options: T.nilable(Options::ProbeHealthOptions)
        ).returns(::Petstore::Client::ApiResult[String])
      end
      def probe_health_with_http_info(probe, options = T.unsafe(nil)); end

      sig do
        params(
          probe: Models::ProbeHealthProbeParameter,
          options: T.nilable(Options::ProbeHealthOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def probe_health_with_streaming_response(probe, options = T.unsafe(nil)); end

      sig do
        params(
          probe: Models::ProbeHealthProbeParameter,
          options: T.nilable(Options::ProbeHealthOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def probe_health_as_request(probe, options = T.unsafe(nil)); end
    end
  end
end
