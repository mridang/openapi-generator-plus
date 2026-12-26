# typed: true

module Petstore::Client
  module Api
    class GetExternalPetInfoServer
      sig { returns(String) }
      def url; end
    end

    class GetExternalPetInfoServerServer0 < GetExternalPetInfoServer
      sig { returns(String) }
      def url; end
    end

    class GetMultiServerPetInfoServer
      sig { returns(String) }
      def url; end
    end

    module GetMultiServerPetInfoServerRegionalRegion
      US = T.let(T.unsafe(nil), String)
      EU = T.let(T.unsafe(nil), String)
      AP = T.let(T.unsafe(nil), String)
    end

    module GetMultiServerPetInfoServerMirrorRegion
      US = T.let(T.unsafe(nil), String)
      EU = T.let(T.unsafe(nil), String)
    end

    module GetMultiServerPetInfoServerChannel
      A_B = T.let(T.unsafe(nil), String)
      IT_S = T.let(T.unsafe(nil), String)
    end

    class GetMultiServerPetInfoServerPrimary < GetMultiServerPetInfoServer
      sig { returns(String) }
      def url; end
    end

    class GetMultiServerPetInfoServerRegional < GetMultiServerPetInfoServer
      sig { returns(String) }
      attr_reader :region

      sig { params(region: String).void }
      def initialize(region:); end

      sig { returns(String) }
      def url; end
    end

    class GetMultiServerPetInfoServerMirror < GetMultiServerPetInfoServer
      sig { returns(String) }
      attr_reader :region

      sig { returns(String) }
      attr_reader :channel

      sig { params(region: String, channel: String).void }
      def initialize(region:, channel:); end

      sig { returns(String) }
      def url; end
    end

    class GetPetByIdServer
      sig { returns(String) }
      def url; end
    end

    class GetPetByIdServerCDNBackedReadEndpointForPetDetails < GetPetByIdServer
      sig { returns(String) }
      def url; end
    end

    class GetStagingPetInfoServer
      sig { returns(String) }
      def url; end
    end

    module GetStagingPetInfoServerEnvironment
      STAGING = T.let(T.unsafe(nil), String)
      SANDBOX = T.let(T.unsafe(nil), String)
    end

    module GetStagingPetInfoServerVersion
      V2 = T.let(T.unsafe(nil), String)
      V3 = T.let(T.unsafe(nil), String)
    end

    class GetStagingPetInfoServerStagingServer < GetStagingPetInfoServer
      sig { returns(String) }
      attr_reader :environment

      sig { returns(String) }
      attr_reader :version

      sig { params(environment: String, version: String).void }
      def initialize(environment:, version:); end

      sig { returns(String) }
      def url; end
    end

    class PetApi < BaseApi
      sig do
        params(
          api_client: T.nilable(::Petstore::Client::ApiClient),
          config: ::Petstore::Client::Configuration,
          authenticator: T.nilable(::Petstore::Client::Auth::Authenticator),
          scheme_authenticators: T::Hash[String, ::Petstore::Client::Auth::Authenticator]
        ).void
      end
      def initialize(api_client = T.unsafe(nil), config = T.unsafe(nil), authenticator = T.unsafe(nil), scheme_authenticators = T.unsafe(nil)); end

      ADD_PET_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet: Models::Pet, options: T.nilable(Options::AddPetOptions)).returns(Models::Pet) }
      def add_pet(pet, options = T.unsafe(nil)); end

      sig do
        params(
          pet: Models::Pet,
          options: T.nilable(Options::AddPetOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Pet])
      end
      def add_pet_with_http_info(pet, options = T.unsafe(nil)); end

      sig do
        params(
          pet: Models::Pet,
          options: T.nilable(Options::AddPetOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def add_pet_with_streaming_response(pet, options = T.unsafe(nil)); end

      sig do
        params(
          pet: Models::Pet,
          options: T.nilable(Options::AddPetOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def add_pet_as_request(pet, options = T.unsafe(nil)); end

      ADD_PET_LABEL_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, pet_label: Models::PetLabel, options: T.nilable(Options::AddPetLabelOptions)).void }
      def add_pet_label(pet_id, pet_label, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          pet_label: Models::PetLabel,
          options: T.nilable(Options::AddPetLabelOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def add_pet_label_with_http_info(pet_id, pet_label, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          pet_label: Models::PetLabel,
          options: T.nilable(Options::AddPetLabelOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def add_pet_label_as_request(pet_id, pet_label, options = T.unsafe(nil)); end

      ADD_PET_LABEL_FORM_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, options: Options::AddPetLabelFormOptions).void }
      def add_pet_label_form(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::AddPetLabelFormOptions
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def add_pet_label_form_with_http_info(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::AddPetLabelFormOptions
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def add_pet_label_form_as_request(pet_id, options); end

      ADD_PET_PHOTOS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, options: Options::AddPetPhotosOptions).returns(T::Array[Models::Photo]) }
      def add_pet_photos(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::AddPetPhotosOptions
        ).returns(::Petstore::Client::ApiResult[T::Array[Models::Photo]])
      end
      def add_pet_photos_with_http_info(pet_id, options); end

      sig { params(pet_id: Integer, options: Options::AddPetPhotosOptions).returns(::Petstore::Client::ByteStream) }
      def add_pet_photos_with_streaming_response(pet_id, options); end

      sig { params(pet_id: Integer, options: Options::AddPetPhotosOptions).returns(::Petstore::Client::BuiltRequest) }
      def add_pet_photos_as_request(pet_id, options); end

      ADD_PET_TREATMENT_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          pet_treatment: Models::PetTreatment,
          options: T.nilable(Options::AddPetTreatmentOptions)
        ).returns(Models::PetTreatment)
      end
      def add_pet_treatment(pet_id, pet_treatment, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          pet_treatment: Models::PetTreatment,
          options: T.nilable(Options::AddPetTreatmentOptions)
        ).returns(::Petstore::Client::ApiResult[Models::PetTreatment])
      end
      def add_pet_treatment_with_http_info(pet_id, pet_treatment, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          pet_treatment: Models::PetTreatment,
          options: T.nilable(Options::AddPetTreatmentOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def add_pet_treatment_with_streaming_response(pet_id, pet_treatment, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          pet_treatment: Models::PetTreatment,
          options: T.nilable(Options::AddPetTreatmentOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def add_pet_treatment_as_request(pet_id, pet_treatment, options = T.unsafe(nil)); end

      APPEND_PET_NOTE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, options: T.nilable(Options::AppendPetNoteOptions)).void }
      def append_pet_note(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::AppendPetNoteOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def append_pet_note_with_http_info(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::AppendPetNoteOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def append_pet_note_as_request(pet_id, options = T.unsafe(nil)); end

      ATTACH_PET_FILES_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, options: Options::AttachPetFilesOptions).returns(Models::ApiResponse) }
      def attach_pet_files(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::AttachPetFilesOptions
        ).returns(::Petstore::Client::ApiResult[Models::ApiResponse])
      end
      def attach_pet_files_with_http_info(pet_id, options); end

      sig { params(pet_id: Integer, options: Options::AttachPetFilesOptions).returns(::Petstore::Client::ByteStream) }
      def attach_pet_files_with_streaming_response(pet_id, options); end

      sig { params(pet_id: Integer, options: Options::AttachPetFilesOptions).returns(::Petstore::Client::BuiltRequest) }
      def attach_pet_files_as_request(pet_id, options); end

      ATTACH_PET_IMAGE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, options: Options::AttachPetImageOptions).returns(Models::ApiResponse) }
      def attach_pet_image(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::AttachPetImageOptions
        ).returns(::Petstore::Client::ApiResult[Models::ApiResponse])
      end
      def attach_pet_image_with_http_info(pet_id, options); end

      sig { params(pet_id: Integer, options: Options::AttachPetImageOptions).returns(::Petstore::Client::ByteStream) }
      def attach_pet_image_with_streaming_response(pet_id, options); end

      sig { params(pet_id: Integer, options: Options::AttachPetImageOptions).returns(::Petstore::Client::BuiltRequest) }
      def attach_pet_image_as_request(pet_id, options); end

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

      DELETE_PET_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, options: T.nilable(Options::DeletePetOptions)).void }
      def delete_pet(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::DeletePetOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def delete_pet_with_http_info(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::DeletePetOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def delete_pet_as_request(pet_id, options = T.unsafe(nil)); end

      DOWNLOAD_PET_DOCUMENT_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          document_id: Integer,
          options: T.nilable(Options::DownloadPetDocumentOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def download_pet_document(pet_id, document_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          document_id: Integer,
          options: T.nilable(Options::DownloadPetDocumentOptions)
        ).returns(::Petstore::Client::ApiResult[::Petstore::Client::ByteStream])
      end
      def download_pet_document_with_http_info(pet_id, document_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          document_id: Integer,
          options: T.nilable(Options::DownloadPetDocumentOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def download_pet_document_as_request(pet_id, document_id, options = T.unsafe(nil)); end

      FIND_PETS_BORN_ON_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(born_on: Date, options: T.nilable(Options::FindPetsBornOnOptions)).returns(T::Array[Models::Pet]) }
      def find_pets_born_on(born_on, options = T.unsafe(nil)); end

      sig do
        params(
          born_on: Date,
          options: T.nilable(Options::FindPetsBornOnOptions)
        ).returns(::Petstore::Client::ApiResult[T::Array[Models::Pet]])
      end
      def find_pets_born_on_with_http_info(born_on, options = T.unsafe(nil)); end

      sig do
        params(
          born_on: Date,
          options: T.nilable(Options::FindPetsBornOnOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def find_pets_born_on_with_streaming_response(born_on, options = T.unsafe(nil)); end

      sig do
        params(
          born_on: Date,
          options: T.nilable(Options::FindPetsBornOnOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def find_pets_born_on_as_request(born_on, options = T.unsafe(nil)); end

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

      GET_EXTERNAL_PET_INFO_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetExternalPetInfoOptions),
          server: T.nilable(GetExternalPetInfoServer)
        ).returns(Models::Pet)
      end
      def get_external_pet_info(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetExternalPetInfoOptions),
          server: T.nilable(GetExternalPetInfoServer)
        ).returns(::Petstore::Client::ApiResult[Models::Pet])
      end
      def get_external_pet_info_with_http_info(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetExternalPetInfoOptions),
          server: T.nilable(GetExternalPetInfoServer)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_external_pet_info_with_streaming_response(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetExternalPetInfoOptions),
          server: T.nilable(GetExternalPetInfoServer)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_external_pet_info_as_request(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      GET_MULTI_SERVER_PET_INFO_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetMultiServerPetInfoOptions),
          server: T.nilable(GetMultiServerPetInfoServer)
        ).returns(Models::Pet)
      end
      def get_multi_server_pet_info(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetMultiServerPetInfoOptions),
          server: T.nilable(GetMultiServerPetInfoServer)
        ).returns(::Petstore::Client::ApiResult[Models::Pet])
      end
      def get_multi_server_pet_info_with_http_info(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetMultiServerPetInfoOptions),
          server: T.nilable(GetMultiServerPetInfoServer)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_multi_server_pet_info_with_streaming_response(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetMultiServerPetInfoOptions),
          server: T.nilable(GetMultiServerPetInfoServer)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_multi_server_pet_info_as_request(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      GET_PET_AVATAR_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetPetAvatarOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_pet_avatar(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetPetAvatarOptions)
        ).returns(::Petstore::Client::ApiResult[::Petstore::Client::ByteStream])
      end
      def get_pet_avatar_with_http_info(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetPetAvatarOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_pet_avatar_as_request(pet_id, options = T.unsafe(nil)); end

      GET_PET_AVATAR_THUMBNAIL_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, options: T.nilable(Options::GetPetAvatarThumbnailOptions)).returns(String) }
      def get_pet_avatar_thumbnail(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetPetAvatarThumbnailOptions)
        ).returns(::Petstore::Client::ApiResult[String])
      end
      def get_pet_avatar_thumbnail_with_http_info(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetPetAvatarThumbnailOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_pet_avatar_thumbnail_with_streaming_response(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetPetAvatarThumbnailOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_pet_avatar_thumbnail_as_request(pet_id, options = T.unsafe(nil)); end

      GET_PET_BY_ID_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetPetByIdOptions),
          server: T.nilable(GetPetByIdServer)
        ).returns(Models::Pet)
      end
      def get_pet_by_id(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetPetByIdOptions),
          server: T.nilable(GetPetByIdServer)
        ).returns(::Petstore::Client::ApiResult[Models::Pet])
      end
      def get_pet_by_id_with_http_info(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetPetByIdOptions),
          server: T.nilable(GetPetByIdServer)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_pet_by_id_with_streaming_response(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetPetByIdOptions),
          server: T.nilable(GetPetByIdServer)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_pet_by_id_as_request(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      GET_PET_BY_NAME_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(name: String, options: Options::GetPetByNameOptions).returns(Models::Pet) }
      def get_pet_by_name(name, options); end

      sig do
        params(
          name: String,
          options: Options::GetPetByNameOptions
        ).returns(::Petstore::Client::ApiResult[Models::Pet])
      end
      def get_pet_by_name_with_http_info(name, options); end

      sig { params(name: String, options: Options::GetPetByNameOptions).returns(::Petstore::Client::ByteStream) }
      def get_pet_by_name_with_streaming_response(name, options); end

      sig { params(name: String, options: Options::GetPetByNameOptions).returns(::Petstore::Client::BuiltRequest) }
      def get_pet_by_name_as_request(name, options); end

      GET_PET_BY_NOTE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: Options::GetPetByNoteOptions).returns(Models::Pet) }
      def get_pet_by_note(options); end

      sig { params(options: Options::GetPetByNoteOptions).returns(::Petstore::Client::ApiResult[Models::Pet]) }
      def get_pet_by_note_with_http_info(options); end

      sig { params(options: Options::GetPetByNoteOptions).returns(::Petstore::Client::ByteStream) }
      def get_pet_by_note_with_streaming_response(options); end

      sig { params(options: Options::GetPetByNoteOptions).returns(::Petstore::Client::BuiltRequest) }
      def get_pet_by_note_as_request(options); end

      GET_PET_PASSPORT_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, options: T.nilable(Options::GetPetPassportOptions)).returns(Models::PetPassport) }
      def get_pet_passport(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetPetPassportOptions)
        ).returns(::Petstore::Client::ApiResult[Models::PetPassport])
      end
      def get_pet_passport_with_http_info(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetPetPassportOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_pet_passport_with_streaming_response(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetPetPassportOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_pet_passport_as_request(pet_id, options = T.unsafe(nil)); end

      GET_PET_PHOTO_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          photo_id: Integer,
          options: T.nilable(Options::GetPetPhotoOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_pet_photo(pet_id, photo_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          photo_id: Integer,
          options: T.nilable(Options::GetPetPhotoOptions)
        ).returns(::Petstore::Client::ApiResult[::Petstore::Client::ByteStream])
      end
      def get_pet_photo_with_http_info(pet_id, photo_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          photo_id: Integer,
          options: T.nilable(Options::GetPetPhotoOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_pet_photo_as_request(pet_id, photo_id, options = T.unsafe(nil)); end

      GET_PET_PHOTO_JPEG_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          photo_id: Integer,
          options: T.nilable(Options::GetPetPhotoJpegOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_pet_photo_jpeg(pet_id, photo_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          photo_id: Integer,
          options: T.nilable(Options::GetPetPhotoJpegOptions)
        ).returns(::Petstore::Client::ApiResult[::Petstore::Client::ByteStream])
      end
      def get_pet_photo_jpeg_with_http_info(pet_id, photo_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          photo_id: Integer,
          options: T.nilable(Options::GetPetPhotoJpegOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_pet_photo_jpeg_as_request(pet_id, photo_id, options = T.unsafe(nil)); end

      GET_PET_PHOTO_PNG_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          photo_id: Integer,
          options: T.nilable(Options::GetPetPhotoPngOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_pet_photo_png(pet_id, photo_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          photo_id: Integer,
          options: T.nilable(Options::GetPetPhotoPngOptions)
        ).returns(::Petstore::Client::ApiResult[::Petstore::Client::ByteStream])
      end
      def get_pet_photo_png_with_http_info(pet_id, photo_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          photo_id: Integer,
          options: T.nilable(Options::GetPetPhotoPngOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_pet_photo_png_as_request(pet_id, photo_id, options = T.unsafe(nil)); end

      GET_PET_SUMMARY_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, as_of: Date, options: Options::GetPetSummaryOptions).returns(String) }
      def get_pet_summary(pet_id, as_of, options); end

      sig do
        params(
          pet_id: Integer,
          as_of: Date,
          options: Options::GetPetSummaryOptions
        ).returns(::Petstore::Client::ApiResult[String])
      end
      def get_pet_summary_with_http_info(pet_id, as_of, options); end

      sig do
        params(
          pet_id: Integer,
          as_of: Date,
          options: Options::GetPetSummaryOptions
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_pet_summary_with_streaming_response(pet_id, as_of, options); end

      sig do
        params(
          pet_id: Integer,
          as_of: Date,
          options: Options::GetPetSummaryOptions
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_pet_summary_as_request(pet_id, as_of, options); end

      GET_PET_TAG_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          tag_name: String,
          options: T.nilable(Options::GetPetTagOptions)
        ).returns(Models::Pet)
      end
      def get_pet_tag(pet_id, tag_name, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          tag_name: String,
          options: T.nilable(Options::GetPetTagOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Pet])
      end
      def get_pet_tag_with_http_info(pet_id, tag_name, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          tag_name: String,
          options: T.nilable(Options::GetPetTagOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_pet_tag_with_streaming_response(pet_id, tag_name, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          tag_name: String,
          options: T.nilable(Options::GetPetTagOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_pet_tag_as_request(pet_id, tag_name, options = T.unsafe(nil)); end

      GET_STAGING_PET_INFO_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetStagingPetInfoOptions),
          server: T.nilable(GetStagingPetInfoServer)
        ).returns(Models::Pet)
      end
      def get_staging_pet_info(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetStagingPetInfoOptions),
          server: T.nilable(GetStagingPetInfoServer)
        ).returns(::Petstore::Client::ApiResult[Models::Pet])
      end
      def get_staging_pet_info_with_http_info(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetStagingPetInfoOptions),
          server: T.nilable(GetStagingPetInfoServer)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_staging_pet_info_with_streaming_response(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::GetStagingPetInfoOptions),
          server: T.nilable(GetStagingPetInfoServer)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_staging_pet_info_as_request(pet_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      LIST_PET_ARCHIVE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::ListPetArchiveOptions)).returns(Models::PetArchivePage) }
      def list_pet_archive(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetArchiveOptions)
        ).returns(::Petstore::Client::ApiResult[Models::PetArchivePage])
      end
      def list_pet_archive_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetArchiveOptions)).returns(::Petstore::Client::ByteStream) }
      def list_pet_archive_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetArchiveOptions)).returns(::Petstore::Client::BuiltRequest) }
      def list_pet_archive_as_request(options = T.unsafe(nil)); end

      LIST_PET_CATALOG_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::ListPetCatalogOptions)).returns(Models::PetCatalogPage) }
      def list_pet_catalog(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetCatalogOptions)
        ).returns(::Petstore::Client::ApiResult[Models::PetCatalogPage])
      end
      def list_pet_catalog_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetCatalogOptions)).returns(::Petstore::Client::ByteStream) }
      def list_pet_catalog_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetCatalogOptions)).returns(::Petstore::Client::BuiltRequest) }
      def list_pet_catalog_as_request(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetCatalogOptions)
        ).returns(::Petstore::Client::Paginator[Models::Pet, String])
      end
      def list_pet_catalog_pages(options = T.unsafe(nil)); end

      LIST_PET_EVENTS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::ListPetEventsOptions)).returns(Models::PetEventPage) }
      def list_pet_events(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetEventsOptions)
        ).returns(::Petstore::Client::ApiResult[Models::PetEventPage])
      end
      def list_pet_events_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetEventsOptions)).returns(::Petstore::Client::ByteStream) }
      def list_pet_events_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetEventsOptions)).returns(::Petstore::Client::BuiltRequest) }
      def list_pet_events_as_request(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetEventsOptions)
        ).returns(::Petstore::Client::Paginator[String, String])
      end
      def list_pet_events_pages(options = T.unsafe(nil)); end

      LIST_PET_FEED_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::ListPetFeedOptions)).returns(T::Array[Models::Pet]) }
      def list_pet_feed(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetFeedOptions)
        ).returns(::Petstore::Client::ApiResult[T::Array[Models::Pet]])
      end
      def list_pet_feed_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetFeedOptions)).returns(::Petstore::Client::ByteStream) }
      def list_pet_feed_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetFeedOptions)).returns(::Petstore::Client::BuiltRequest) }
      def list_pet_feed_as_request(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetFeedOptions)
        ).returns(::Petstore::Client::Paginator[Models::Pet, NilClass])
      end
      def list_pet_feed_pages(options = T.unsafe(nil)); end

      LIST_PET_MATCHES_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::ListPetMatchesOptions)).returns(Models::PetMatchPage) }
      def list_pet_matches(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetMatchesOptions)
        ).returns(::Petstore::Client::ApiResult[Models::PetMatchPage])
      end
      def list_pet_matches_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetMatchesOptions)).returns(::Petstore::Client::ByteStream) }
      def list_pet_matches_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetMatchesOptions)).returns(::Petstore::Client::BuiltRequest) }
      def list_pet_matches_as_request(options = T.unsafe(nil)); end

      LIST_PET_NEXT_URL_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::ListPetNextUrlOptions)).returns(Models::PetNextUrlPage) }
      def list_pet_next_url(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetNextUrlOptions)
        ).returns(::Petstore::Client::ApiResult[Models::PetNextUrlPage])
      end
      def list_pet_next_url_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetNextUrlOptions)).returns(::Petstore::Client::ByteStream) }
      def list_pet_next_url_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetNextUrlOptions)).returns(::Petstore::Client::BuiltRequest) }
      def list_pet_next_url_as_request(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetNextUrlOptions)
        ).returns(::Petstore::Client::Paginator[Models::Pet, NilClass])
      end
      def list_pet_next_url_pages(options = T.unsafe(nil)); end

      LIST_PET_NOTES_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::ListPetNotesOptions)).returns(Models::PetNotePage) }
      def list_pet_notes(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetNotesOptions)
        ).returns(::Petstore::Client::ApiResult[Models::PetNotePage])
      end
      def list_pet_notes_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetNotesOptions)).returns(::Petstore::Client::ByteStream) }
      def list_pet_notes_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetNotesOptions)).returns(::Petstore::Client::BuiltRequest) }
      def list_pet_notes_as_request(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetNotesOptions)
        ).returns(::Petstore::Client::Paginator[String, String])
      end
      def list_pet_notes_pages(options = T.unsafe(nil)); end

      LIST_PET_OFFSETS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::ListPetOffsetsOptions)).returns(Models::PetOffsetPage) }
      def list_pet_offsets(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetOffsetsOptions)
        ).returns(::Petstore::Client::ApiResult[Models::PetOffsetPage])
      end
      def list_pet_offsets_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetOffsetsOptions)).returns(::Petstore::Client::ByteStream) }
      def list_pet_offsets_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetOffsetsOptions)).returns(::Petstore::Client::BuiltRequest) }
      def list_pet_offsets_as_request(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetOffsetsOptions)
        ).returns(::Petstore::Client::Paginator[Models::Pet, Integer])
      end
      def list_pet_offsets_pages(options = T.unsafe(nil)); end

      LIST_PET_PAGE_NUMBERS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::ListPetPageNumbersOptions)).returns(Models::PetPageNumberPage) }
      def list_pet_page_numbers(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetPageNumbersOptions)
        ).returns(::Petstore::Client::ApiResult[Models::PetPageNumberPage])
      end
      def list_pet_page_numbers_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetPageNumbersOptions)).returns(::Petstore::Client::ByteStream) }
      def list_pet_page_numbers_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetPageNumbersOptions)).returns(::Petstore::Client::BuiltRequest) }
      def list_pet_page_numbers_as_request(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetPageNumbersOptions)
        ).returns(::Petstore::Client::Paginator[Models::Pet, Integer])
      end
      def list_pet_page_numbers_pages(options = T.unsafe(nil)); end

      LIST_PETS_AFTER_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::ListPetsAfterOptions)).returns(Models::PetAfterPage) }
      def list_pets_after(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetsAfterOptions)
        ).returns(::Petstore::Client::ApiResult[Models::PetAfterPage])
      end
      def list_pets_after_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetsAfterOptions)).returns(::Petstore::Client::ByteStream) }
      def list_pets_after_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListPetsAfterOptions)).returns(::Petstore::Client::BuiltRequest) }
      def list_pets_after_as_request(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListPetsAfterOptions)
        ).returns(::Petstore::Client::Paginator[Models::Pet, String])
      end
      def list_pets_after_pages(options = T.unsafe(nil)); end

      POST_NOTE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(post_note_request: Models::PostNoteRequest, options: T.nilable(Options::PostNoteOptions)).void }
      def post_note(post_note_request, options = T.unsafe(nil)); end

      sig do
        params(
          post_note_request: Models::PostNoteRequest,
          options: T.nilable(Options::PostNoteOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def post_note_with_http_info(post_note_request, options = T.unsafe(nil)); end

      sig do
        params(
          post_note_request: Models::PostNoteRequest,
          options: T.nilable(Options::PostNoteOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def post_note_as_request(post_note_request, options = T.unsafe(nil)); end

      POST_NOTE_XML_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(post_note_request: Models::PostNoteRequest, options: T.nilable(Options::PostNoteXmlOptions)).void }
      def post_note_xml(post_note_request, options = T.unsafe(nil)); end

      sig do
        params(
          post_note_request: Models::PostNoteRequest,
          options: T.nilable(Options::PostNoteXmlOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def post_note_xml_with_http_info(post_note_request, options = T.unsafe(nil)); end

      sig do
        params(
          post_note_request: Models::PostNoteRequest,
          options: T.nilable(Options::PostNoteXmlOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def post_note_xml_as_request(post_note_request, options = T.unsafe(nil)); end

      READ_PET_AS_MACHINE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, options: T.nilable(Options::ReadPetAsMachineOptions)).returns(Models::Pet) }
      def read_pet_as_machine(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::ReadPetAsMachineOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Pet])
      end
      def read_pet_as_machine_with_http_info(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::ReadPetAsMachineOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def read_pet_as_machine_with_streaming_response(pet_id, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          options: T.nilable(Options::ReadPetAsMachineOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def read_pet_as_machine_as_request(pet_id, options = T.unsafe(nil)); end

      RECORD_PET_CATALOG_ENTRY_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          pet_store_catalog_entry_revision_history_snapshot_audit_trail_record_item_descriptor_with_extended_metadata_fields: Models::PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields,
          options: T.nilable(Options::RecordPetCatalogEntryOptions)
        ).void
      end
      def record_pet_catalog_entry(pet_id, pet_store_catalog_entry_revision_history_snapshot_audit_trail_record_item_descriptor_with_extended_metadata_fields, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          pet_store_catalog_entry_revision_history_snapshot_audit_trail_record_item_descriptor_with_extended_metadata_fields: Models::PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields,
          options: T.nilable(Options::RecordPetCatalogEntryOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def record_pet_catalog_entry_with_http_info(pet_id, pet_store_catalog_entry_revision_history_snapshot_audit_trail_record_item_descriptor_with_extended_metadata_fields, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          pet_store_catalog_entry_revision_history_snapshot_audit_trail_record_item_descriptor_with_extended_metadata_fields: Models::PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields,
          options: T.nilable(Options::RecordPetCatalogEntryOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def record_pet_catalog_entry_as_request(pet_id, pet_store_catalog_entry_revision_history_snapshot_audit_trail_record_item_descriptor_with_extended_metadata_fields, options = T.unsafe(nil)); end

      REGISTER_PET_WEBHOOK_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, options: Options::RegisterPetWebhookOptions).void }
      def register_pet_webhook(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::RegisterPetWebhookOptions
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def register_pet_webhook_with_http_info(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::RegisterPetWebhookOptions
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def register_pet_webhook_as_request(pet_id, options); end

      SCHEDULE_PET_REMINDER_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          options: Options::SchedulePetReminderOptions,
          pet_label: T.nilable(Models::PetLabel)
        ).void
      end
      def schedule_pet_reminder(pet_id, options, pet_label); end

      sig do
        params(
          pet_id: Integer,
          options: Options::SchedulePetReminderOptions,
          pet_label: T.nilable(Models::PetLabel)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def schedule_pet_reminder_with_http_info(pet_id, options, pet_label); end

      sig do
        params(
          pet_id: Integer,
          options: Options::SchedulePetReminderOptions,
          pet_label: T.nilable(Models::PetLabel)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def schedule_pet_reminder_as_request(pet_id, options, pet_label); end

      SEARCH_PETS_BY_OWNER_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: Options::SearchPetsByOwnerOptions).returns(Models::PetNotePage) }
      def search_pets_by_owner(options); end

      sig do
        params(
          options: Options::SearchPetsByOwnerOptions
        ).returns(::Petstore::Client::ApiResult[Models::PetNotePage])
      end
      def search_pets_by_owner_with_http_info(options); end

      sig { params(options: Options::SearchPetsByOwnerOptions).returns(::Petstore::Client::ByteStream) }
      def search_pets_by_owner_with_streaming_response(options); end

      sig { params(options: Options::SearchPetsByOwnerOptions).returns(::Petstore::Client::BuiltRequest) }
      def search_pets_by_owner_as_request(options); end

      sig { params(options: Options::SearchPetsByOwnerOptions).returns(::Petstore::Client::Paginator[String, String]) }
      def search_pets_by_owner_pages(options); end

      SET_PET_AVATAR_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          set_pet_avatar_request: Models::SetPetAvatarRequest,
          options: T.nilable(Options::SetPetAvatarOptions)
        ).void
      end
      def set_pet_avatar(pet_id, set_pet_avatar_request, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          set_pet_avatar_request: Models::SetPetAvatarRequest,
          options: T.nilable(Options::SetPetAvatarOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def set_pet_avatar_with_http_info(pet_id, set_pet_avatar_request, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          set_pet_avatar_request: Models::SetPetAvatarRequest,
          options: T.nilable(Options::SetPetAvatarOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def set_pet_avatar_as_request(pet_id, set_pet_avatar_request, options = T.unsafe(nil)); end

      SET_PET_AVATAR_JPEG_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::SetPetAvatarJpegOptions)
        ).void
      end
      def set_pet_avatar_jpeg(pet_id, body, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::SetPetAvatarJpegOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def set_pet_avatar_jpeg_with_http_info(pet_id, body, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::SetPetAvatarJpegOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def set_pet_avatar_jpeg_as_request(pet_id, body, options = T.unsafe(nil)); end

      SET_PET_AVATAR_PNG_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::SetPetAvatarPngOptions)
        ).void
      end
      def set_pet_avatar_png(pet_id, body, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::SetPetAvatarPngOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def set_pet_avatar_png_with_http_info(pet_id, body, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::SetPetAvatarPngOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def set_pet_avatar_png_as_request(pet_id, body, options = T.unsafe(nil)); end

      SET_PET_AVATAR_THUMBNAIL_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          set_pet_avatar_thumbnail_request: Models::SetPetAvatarThumbnailRequest,
          options: T.nilable(Options::SetPetAvatarThumbnailOptions)
        ).void
      end
      def set_pet_avatar_thumbnail(pet_id, set_pet_avatar_thumbnail_request, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          set_pet_avatar_thumbnail_request: Models::SetPetAvatarThumbnailRequest,
          options: T.nilable(Options::SetPetAvatarThumbnailOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def set_pet_avatar_thumbnail_with_http_info(pet_id, set_pet_avatar_thumbnail_request, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          set_pet_avatar_thumbnail_request: Models::SetPetAvatarThumbnailRequest,
          options: T.nilable(Options::SetPetAvatarThumbnailOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def set_pet_avatar_thumbnail_as_request(pet_id, set_pet_avatar_thumbnail_request, options = T.unsafe(nil)); end

      SET_PET_PREFERENCES_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, options: Options::SetPetPreferencesOptions).returns(Models::ApiResponse) }
      def set_pet_preferences(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::SetPetPreferencesOptions
        ).returns(::Petstore::Client::ApiResult[Models::ApiResponse])
      end
      def set_pet_preferences_with_http_info(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::SetPetPreferencesOptions
        ).returns(::Petstore::Client::ByteStream)
      end
      def set_pet_preferences_with_streaming_response(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::SetPetPreferencesOptions
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def set_pet_preferences_as_request(pet_id, options); end

      UPDATE_PET_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          pet: Models::Pet,
          options: T.nilable(Options::UpdatePetOptions)
        ).returns(Models::Pet)
      end
      def update_pet(pet_id, pet, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          pet: Models::Pet,
          options: T.nilable(Options::UpdatePetOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Pet])
      end
      def update_pet_with_http_info(pet_id, pet, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          pet: Models::Pet,
          options: T.nilable(Options::UpdatePetOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def update_pet_with_streaming_response(pet_id, pet, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          pet: Models::Pet,
          options: T.nilable(Options::UpdatePetOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def update_pet_as_request(pet_id, pet, options = T.unsafe(nil)); end

      UPDATE_PET_PROFILE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          pet_profile_update: Models::PetProfileUpdate,
          options: T.nilable(Options::UpdatePetProfileOptions)
        ).void
      end
      def update_pet_profile(pet_id, pet_profile_update, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          pet_profile_update: Models::PetProfileUpdate,
          options: T.nilable(Options::UpdatePetProfileOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def update_pet_profile_with_http_info(pet_id, pet_profile_update, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          pet_profile_update: Models::PetProfileUpdate,
          options: T.nilable(Options::UpdatePetProfileOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def update_pet_profile_as_request(pet_id, pet_profile_update, options = T.unsafe(nil)); end

      UPLOAD_PET_CERTIFICATE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, options: Options::UploadPetCertificateOptions).returns(Models::ApiResponse) }
      def upload_pet_certificate(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::UploadPetCertificateOptions
        ).returns(::Petstore::Client::ApiResult[Models::ApiResponse])
      end
      def upload_pet_certificate_with_http_info(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::UploadPetCertificateOptions
        ).returns(::Petstore::Client::ByteStream)
      end
      def upload_pet_certificate_with_streaming_response(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::UploadPetCertificateOptions
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def upload_pet_certificate_as_request(pet_id, options); end

      UPLOAD_PET_DOCUMENT_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(pet_id: Integer, options: Options::UploadPetDocumentOptions).returns(Models::ApiResponse) }
      def upload_pet_document(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::UploadPetDocumentOptions
        ).returns(::Petstore::Client::ApiResult[Models::ApiResponse])
      end
      def upload_pet_document_with_http_info(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::UploadPetDocumentOptions
        ).returns(::Petstore::Client::ByteStream)
      end
      def upload_pet_document_with_streaming_response(pet_id, options); end

      sig do
        params(
          pet_id: Integer,
          options: Options::UploadPetDocumentOptions
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def upload_pet_document_as_request(pet_id, options); end

      UPLOAD_PET_DOCUMENT_OCTET_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::UploadPetDocumentOctetOptions)
        ).returns(Models::ApiResponse)
      end
      def upload_pet_document_octet(pet_id, body, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::UploadPetDocumentOctetOptions)
        ).returns(::Petstore::Client::ApiResult[Models::ApiResponse])
      end
      def upload_pet_document_octet_with_http_info(pet_id, body, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::UploadPetDocumentOctetOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def upload_pet_document_octet_with_streaming_response(pet_id, body, options = T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::UploadPetDocumentOctetOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def upload_pet_document_octet_as_request(pet_id, body, options = T.unsafe(nil)); end

      UPLOAD_PET_SCAN_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          pet_id: Integer,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::UploadPetScanOptions),
          request_content_type: T.nilable(String)
        ).returns(::Petstore::Client::ByteStream)
      end
      def upload_pet_scan(pet_id, body, options = T.unsafe(nil), request_content_type: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::UploadPetScanOptions),
          request_content_type: T.nilable(String)
        ).returns(::Petstore::Client::ApiResult[::Petstore::Client::ByteStream])
      end
      def upload_pet_scan_with_http_info(pet_id, body, options = T.unsafe(nil), request_content_type: T.unsafe(nil)); end

      sig do
        params(
          pet_id: Integer,
          body: ::Petstore::Client::BodySource,
          options: T.nilable(Options::UploadPetScanOptions),
          request_content_type: T.nilable(String)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def upload_pet_scan_as_request(pet_id, body, options = T.unsafe(nil), request_content_type: T.unsafe(nil)); end
    end
  end
end
