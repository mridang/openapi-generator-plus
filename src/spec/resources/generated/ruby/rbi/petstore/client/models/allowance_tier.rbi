# typed: true

module Petstore::Client::Models
  class AllowanceTier < Dry::Struct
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

    sig { params(kwargs: T.untyped).returns(AllowanceTier) }
    def with(**kwargs); end

    sig { returns(T.nilable(Integer)) }
    attr_reader :level

    sig { returns(T.nilable(String)) }
    attr_reader :name

    sig { returns(T.untyped) }
    attr_reader :meta

    sig { returns(T.nilable(Integer)) }
    attr_reader :serial

    sig { returns(T.nilable(String)) }
    attr_reader :note

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :tags

    sig { returns(T.nilable(T::Hash[String, String])) }
    attr_reader :extras
  end
end
