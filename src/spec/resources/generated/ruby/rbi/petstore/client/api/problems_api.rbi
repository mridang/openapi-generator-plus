# typed: true

module Petstore::Client
  module Api
    class ProblemsApi < BaseApi
      sig do
        params(
          api_client: T.nilable(::Petstore::Client::ApiClient),
          config: ::Petstore::Client::Configuration,
          authenticator: T.nilable(::Petstore::Client::Auth::Authenticator),
          scheme_authenticators: T::Hash[String, ::Petstore::Client::Auth::Authenticator]
        ).void
      end
      def initialize(api_client = T.unsafe(nil), config = T.unsafe(nil), authenticator = T.unsafe(nil), scheme_authenticators = T.unsafe(nil)); end

      GET_FALLBACK_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(fallback_id: String, options: T.nilable(Options::GetFallbackOptions)).returns(Models::Result) }
      def get_fallback(fallback_id, options = T.unsafe(nil)); end

      sig do
        params(
          fallback_id: String,
          options: T.nilable(Options::GetFallbackOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Result])
      end
      def get_fallback_with_http_info(fallback_id, options = T.unsafe(nil)); end

      sig do
        params(
          fallback_id: String,
          options: T.nilable(Options::GetFallbackOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_fallback_with_streaming_response(fallback_id, options = T.unsafe(nil)); end

      sig do
        params(
          fallback_id: String,
          options: T.nilable(Options::GetFallbackOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_fallback_as_request(fallback_id, options = T.unsafe(nil)); end

      GET_MEMBER_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(member_id: String, options: T.nilable(Options::GetMemberOptions)).returns(Models::Result) }
      def get_member(member_id, options = T.unsafe(nil)); end

      sig do
        params(
          member_id: String,
          options: T.nilable(Options::GetMemberOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Result])
      end
      def get_member_with_http_info(member_id, options = T.unsafe(nil)); end

      sig do
        params(
          member_id: String,
          options: T.nilable(Options::GetMemberOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_member_with_streaming_response(member_id, options = T.unsafe(nil)); end

      sig do
        params(
          member_id: String,
          options: T.nilable(Options::GetMemberOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_member_as_request(member_id, options = T.unsafe(nil)); end

      GET_PROJECT_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(project_id: String, options: T.nilable(Options::GetProjectOptions)).returns(Models::Result) }
      def get_project(project_id, options = T.unsafe(nil)); end

      sig do
        params(
          project_id: String,
          options: T.nilable(Options::GetProjectOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Result])
      end
      def get_project_with_http_info(project_id, options = T.unsafe(nil)); end

      sig do
        params(
          project_id: String,
          options: T.nilable(Options::GetProjectOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_project_with_streaming_response(project_id, options = T.unsafe(nil)); end

      sig do
        params(
          project_id: String,
          options: T.nilable(Options::GetProjectOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_project_as_request(project_id, options = T.unsafe(nil)); end

      GET_RANGE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(range_id: String, options: T.nilable(Options::GetRangeOptions)).returns(Models::Result) }
      def get_range(range_id, options = T.unsafe(nil)); end

      sig do
        params(
          range_id: String,
          options: T.nilable(Options::GetRangeOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Result])
      end
      def get_range_with_http_info(range_id, options = T.unsafe(nil)); end

      sig do
        params(
          range_id: String,
          options: T.nilable(Options::GetRangeOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_range_with_streaming_response(range_id, options = T.unsafe(nil)); end

      sig do
        params(
          range_id: String,
          options: T.nilable(Options::GetRangeOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_range_as_request(range_id, options = T.unsafe(nil)); end

      GET_UPSTREAM_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(upstream_id: String, options: T.nilable(Options::GetUpstreamOptions)).returns(Models::Result) }
      def get_upstream(upstream_id, options = T.unsafe(nil)); end

      sig do
        params(
          upstream_id: String,
          options: T.nilable(Options::GetUpstreamOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Result])
      end
      def get_upstream_with_http_info(upstream_id, options = T.unsafe(nil)); end

      sig do
        params(
          upstream_id: String,
          options: T.nilable(Options::GetUpstreamOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_upstream_with_streaming_response(upstream_id, options = T.unsafe(nil)); end

      sig do
        params(
          upstream_id: String,
          options: T.nilable(Options::GetUpstreamOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_upstream_as_request(upstream_id, options = T.unsafe(nil)); end

      TAKE_LOCK_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(lock_id: String, options: T.nilable(Options::TakeLockOptions)).returns(Models::Result) }
      def take_lock(lock_id, options = T.unsafe(nil)); end

      sig do
        params(
          lock_id: String,
          options: T.nilable(Options::TakeLockOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Result])
      end
      def take_lock_with_http_info(lock_id, options = T.unsafe(nil)); end

      sig do
        params(
          lock_id: String,
          options: T.nilable(Options::TakeLockOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def take_lock_with_streaming_response(lock_id, options = T.unsafe(nil)); end

      sig do
        params(
          lock_id: String,
          options: T.nilable(Options::TakeLockOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def take_lock_as_request(lock_id, options = T.unsafe(nil)); end
    end
  end
end
