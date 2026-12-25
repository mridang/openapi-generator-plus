# typed: true

module Petstore::Client::Models
  class Sparse < Dry::Struct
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

    sig { params(kwargs: T.untyped).returns(Sparse) }
    def with(**kwargs); end

    ADDITIONAL_PROPERTIES = T.let(T.unsafe(nil), T::Boolean)
    ADDITIONAL_PROPERTIES_TYPE = T.let(T.unsafe(nil), String)
    ADDITIONAL_PROPERTIES_NULLABLE = T.let(T.unsafe(nil), T::Boolean)

    sig { returns(T.nilable(T::Hash[String, T.nilable(String)])) }
    attr_reader :additional_properties

    sig { returns(T.nilable(String)) }
    attr_reader :label
  end
end
