# typed: true

module Petstore::Client
  module Api
    class NoticesApi < BaseApi
      sig do
        params(
          api_client: T.nilable(::Petstore::Client::ApiClient),
          config: ::Petstore::Client::Configuration,
          authenticator: T.nilable(::Petstore::Client::Auth::Authenticator),
          scheme_authenticators: T::Hash[String, ::Petstore::Client::Auth::Authenticator]
        ).void
      end
      def initialize(api_client = T.unsafe(nil), config = T.unsafe(nil), authenticator = T.unsafe(nil), scheme_authenticators = T.unsafe(nil)); end

      ACKNOWLEDGE_NOTICE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::AcknowledgeNoticeOptions)).returns(Models::NoticeAcknowledgement) }
      def acknowledge_notice(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::AcknowledgeNoticeOptions)
        ).returns(::Petstore::Client::ApiResult[Models::NoticeAcknowledgement])
      end
      def acknowledge_notice_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::AcknowledgeNoticeOptions)).returns(::Petstore::Client::ByteStream) }
      def acknowledge_notice_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::AcknowledgeNoticeOptions)).returns(::Petstore::Client::BuiltRequest) }
      def acknowledge_notice_as_request(options = T.unsafe(nil)); end

      ATTACH_NOTICE_IMAGE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::AttachNoticeImageOptions),
          request_content_type: T.nilable(String)
        ).void
      end
      def attach_notice_image(body, options = T.unsafe(nil), request_content_type: T.unsafe(nil)); end

      sig do
        params(
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::AttachNoticeImageOptions),
          request_content_type: T.nilable(String)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def attach_notice_image_with_http_info(body, options = T.unsafe(nil), request_content_type: T.unsafe(nil)); end

      sig do
        params(
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::AttachNoticeImageOptions),
          request_content_type: T.nilable(String)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def attach_notice_image_as_request(body, options = T.unsafe(nil), request_content_type: T.unsafe(nil)); end
    end
  end
end
