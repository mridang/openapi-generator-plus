# typed: true

module Petstore::Client::Models
  class PetHousingUpdate < Dry::Struct
    ATTRIBUTE_MAP = T.let(T.unsafe(nil), T::Hash[Symbol, String])
    JSON_KEY_MAP = T.let(T.unsafe(nil), T::Hash[String, Symbol])
    OPENAPI_TYPES = T.let(T.unsafe(nil), T::Hash[Symbol, String])
    OPENAPI_FORMATS = T.let(T.unsafe(nil), T::Hash[Symbol, String])
    REQUIRED_NULLABLE = T.let(T.unsafe(nil), T::Hash[Symbol, T::Boolean])
    THREE_STATE = T.let(T.unsafe(nil), T::Hash[Symbol, T::Boolean])
    PASSWORD_ATTRIBUTES = T.let(T.unsafe(nil), T::Hash[Symbol, T::Boolean])
    OPENAPI_DISCRIMINATOR_NAME = T.let(T.unsafe(nil), String)
    OPENAPI_DISCRIMINATOR_MAPPING = T.let(T.unsafe(nil), T::Hash[String, String])

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build_subtype(arg0); end

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end

    sig { params(kwargs: T.untyped).returns(PetHousingUpdate) }
    def with(**kwargs); end

    sig { returns(String) }
    attr_reader :kind

    sig { returns(T.nilable(String)) }
    attr_reader :address
  end
end
