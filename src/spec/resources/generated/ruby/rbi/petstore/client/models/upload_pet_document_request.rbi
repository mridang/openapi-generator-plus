# typed: true

module Petstore::Client::Models
  class UploadPetDocumentRequest < Dry::Struct
    class DocumentTypeEnum
      HEALTH_CERTIFICATE = T.let(T.unsafe(nil), String)
      VACCINATION_RECORD = T.let(T.unsafe(nil), String)
      MICROCHIP_RECORD = T.let(T.unsafe(nil), String)
      VALUES = T.let(T.unsafe(nil), T::Array[String])

      sig { returns(T::Array[String]) }
      def self.all_vars; end

      sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
      def self.validate!(arg0); end
    end

    ATTRIBUTE_MAP = T.let(T.unsafe(nil), T::Hash[Symbol, String])
    JSON_KEY_MAP = T.let(T.unsafe(nil), T::Hash[String, Symbol])
    OPENAPI_TYPES = T.let(T.unsafe(nil), T::Hash[Symbol, String])
    OPENAPI_FORMATS = T.let(T.unsafe(nil), T::Hash[Symbol, String])
    REQUIRED_NULLABLE = T.let(T.unsafe(nil), T::Hash[Symbol, T::Boolean])
    PASSWORD_ATTRIBUTES = T.let(T.unsafe(nil), T::Hash[Symbol, T::Boolean])

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end

    sig { params(kwargs: T.untyped).returns(UploadPetDocumentRequest) }
    def with(**kwargs); end

    sig { returns(File) }
    attr_reader :file

    sig { returns(T.nilable(String)) }
    attr_reader :document_type

    sig { returns(T.nilable(String)) }
    attr_reader :notes

    sig { returns(T.nilable(T::Boolean)) }
    attr_reader :is_primary

    sig { returns(T.nilable(Integer)) }
    attr_reader :page_count

    sig { returns(T.nilable(Time)) }
    attr_reader :taken_at

    sig { returns(T.nilable(String)) }
    attr_reader :swatch
  end
end
