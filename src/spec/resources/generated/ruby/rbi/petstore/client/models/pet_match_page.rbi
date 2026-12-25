# typed: true

module Petstore::Client::Models
  class PetMatchPage < Dry::Struct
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

    sig { params(kwargs: T.untyped).returns(PetMatchPage) }
    def with(**kwargs); end

    sig { returns(T.nilable(T::Array[Pet])) }
    attr_reader :pets

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :owners

    sig { returns(T.nilable(String)) }
    attr_reader :next_cursor
  end
end
