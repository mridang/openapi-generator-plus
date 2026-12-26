# typed: true

module Petstore::Client
  module Api
    class DocumentsApi < BaseApi
      sig do
        params(
          api_client: T.nilable(::Petstore::Client::ApiClient),
          config: ::Petstore::Client::Configuration,
          authenticator: T.nilable(::Petstore::Client::Auth::Authenticator),
          scheme_authenticators: T::Hash[String, ::Petstore::Client::Auth::Authenticator]
        ).void
      end
      def initialize(api_client = T.unsafe(nil), config = T.unsafe(nil), authenticator = T.unsafe(nil), scheme_authenticators = T.unsafe(nil)); end

      SEARCH_DOCUMENTS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::SearchDocumentsOptions)).returns(Models::DocumentShapes) }
      def search_documents(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::SearchDocumentsOptions)
        ).returns(::Petstore::Client::ApiResult[Models::DocumentShapes])
      end
      def search_documents_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::SearchDocumentsOptions)).returns(::Petstore::Client::ByteStream) }
      def search_documents_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::SearchDocumentsOptions)).returns(::Petstore::Client::BuiltRequest) }
      def search_documents_as_request(options = T.unsafe(nil)); end
    end
  end
end
