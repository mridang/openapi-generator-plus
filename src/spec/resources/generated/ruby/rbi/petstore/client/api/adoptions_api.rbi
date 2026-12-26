# typed: true

module Petstore::Client
  module Api
    class AdoptionsApi < BaseApi
      sig do
        params(
          api_client: T.nilable(::Petstore::Client::ApiClient),
          config: ::Petstore::Client::Configuration,
          authenticator: T.nilable(::Petstore::Client::Auth::Authenticator),
          scheme_authenticators: T::Hash[String, ::Petstore::Client::Auth::Authenticator]
        ).void
      end
      def initialize(api_client = T.unsafe(nil), config = T.unsafe(nil), authenticator = T.unsafe(nil), scheme_authenticators = T.unsafe(nil)); end

      CREATE_ADOPTION_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          adoption: Models::Adoption,
          options: T.nilable(Options::CreateAdoptionOptions)
        ).returns(Models::Adoption)
      end
      def create_adoption(adoption, options = T.unsafe(nil)); end

      sig do
        params(
          adoption: Models::Adoption,
          options: T.nilable(Options::CreateAdoptionOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Adoption])
      end
      def create_adoption_with_http_info(adoption, options = T.unsafe(nil)); end

      sig do
        params(
          adoption: Models::Adoption,
          options: T.nilable(Options::CreateAdoptionOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def create_adoption_with_streaming_response(adoption, options = T.unsafe(nil)); end

      sig do
        params(
          adoption: Models::Adoption,
          options: T.nilable(Options::CreateAdoptionOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def create_adoption_as_request(adoption, options = T.unsafe(nil)); end

      FIND_PETS_BY_STATUS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::FindPetsByStatusOptions)).returns(T::Array[Models::Pet]) }
      def find_pets_by_status(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::FindPetsByStatusOptions)
        ).returns(::Petstore::Client::ApiResult[T::Array[Models::Pet]])
      end
      def find_pets_by_status_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::FindPetsByStatusOptions)).returns(::Petstore::Client::ByteStream) }
      def find_pets_by_status_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::FindPetsByStatusOptions)).returns(::Petstore::Client::BuiltRequest) }
      def find_pets_by_status_as_request(options = T.unsafe(nil)); end

      GET_ADOPTION_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          adoption_id: String,
          options: T.nilable(Options::GetAdoptionOptions)
        ).returns(Models::AdoptionResult)
      end
      def get_adoption(adoption_id, options = T.unsafe(nil)); end

      sig do
        params(
          adoption_id: String,
          options: T.nilable(Options::GetAdoptionOptions)
        ).returns(::Petstore::Client::ApiResult[Models::AdoptionResult])
      end
      def get_adoption_with_http_info(adoption_id, options = T.unsafe(nil)); end

      sig do
        params(
          adoption_id: String,
          options: T.nilable(Options::GetAdoptionOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_adoption_with_streaming_response(adoption_id, options = T.unsafe(nil)); end

      sig do
        params(
          adoption_id: String,
          options: T.nilable(Options::GetAdoptionOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_adoption_as_request(adoption_id, options = T.unsafe(nil)); end

      UPLOAD_ADOPTION_CONTRACT_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          adoption_id: String,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::UploadAdoptionContractOptions)
        ).void
      end
      def upload_adoption_contract(adoption_id, body, options = T.unsafe(nil)); end

      sig do
        params(
          adoption_id: String,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::UploadAdoptionContractOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def upload_adoption_contract_with_http_info(adoption_id, body, options = T.unsafe(nil)); end

      sig do
        params(
          adoption_id: String,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::UploadAdoptionContractOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def upload_adoption_contract_as_request(adoption_id, body, options = T.unsafe(nil)); end
    end
  end
end
