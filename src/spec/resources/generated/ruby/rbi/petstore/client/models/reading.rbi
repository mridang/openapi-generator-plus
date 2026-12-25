# typed: true

module Petstore::Client::Models
  class Reading < Dry::Struct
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

    sig { params(kwargs: T.untyped).returns(Reading) }
    def with(**kwargs); end

    sig { returns(ReadingLevel) }
    attr_reader :level

    sig { returns(T.nilable(ReadingShape)) }
    attr_reader :shape

    sig { returns(T.nilable(ReadingInlineLevel)) }
    attr_reader :inline_level

    sig { returns(T.untyped) }
    attr_reader :nothing
  end
end
