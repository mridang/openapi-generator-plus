# typed: true

module Petstore::Client::Models
  class DecimalContainers < Dry::Struct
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

    sig { params(kwargs: T.untyped).returns(DecimalContainers) }
    def with(**kwargs); end

    sig { returns(T.nilable(T::Array[BigDecimal])) }
    attr_reader :amounts

    sig { returns(T.nilable(T::Set[BigDecimal])) }
    attr_reader :unique_amounts

    sig { returns(T.nilable(T::Hash[String, BigDecimal])) }
    attr_reader :amounts_by_name
  end
end
