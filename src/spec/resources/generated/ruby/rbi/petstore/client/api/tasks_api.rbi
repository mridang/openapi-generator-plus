# typed: true

module Petstore::Client
  module Api
    class TasksApi < BaseApi
      sig do
        params(
          api_client: T.nilable(::Petstore::Client::ApiClient),
          config: ::Petstore::Client::Configuration,
          authenticator: T.nilable(::Petstore::Client::Auth::Authenticator),
          scheme_authenticators: T::Hash[String, ::Petstore::Client::Auth::Authenticator]
        ).void
      end
      def initialize(api_client = T.unsafe(nil), config = T.unsafe(nil), authenticator = T.unsafe(nil), scheme_authenticators = T.unsafe(nil)); end

      GET_CURRENT_TASK_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::GetCurrentTaskOptions)).returns(Models::Task) }
      def get_current_task(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetCurrentTaskOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Task])
      end
      def get_current_task_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetCurrentTaskOptions)).returns(::Petstore::Client::ByteStream) }
      def get_current_task_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetCurrentTaskOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_current_task_as_request(options = T.unsafe(nil)); end
    end
  end
end
