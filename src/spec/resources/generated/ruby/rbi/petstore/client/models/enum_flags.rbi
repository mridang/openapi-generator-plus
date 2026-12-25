# typed: true

module Petstore::Client::Models
  class EnumFlags < Dry::Struct
    class FlagEnum
      TRUE_ = T.let(T.unsafe(nil), T::Boolean)
      VALUES = T.let(T.unsafe(nil), T::Array[T::Boolean])

      sig { returns(T::Array[T::Boolean]) }
      def self.all_vars; end

      sig { params(arg0: T.nilable(T::Boolean)).returns(T.nilable(T::Boolean)) }
      def self.validate!(arg0); end
    end

    class RatioEnum
      NUMBER_1_DOT_5 = T.let(T.unsafe(nil), Float)
      NUMBER_2_DOT_5 = T.let(T.unsafe(nil), Float)
      VALUES = T.let(T.unsafe(nil), T::Array[Float])

      sig { returns(T::Array[Float]) }
      def self.all_vars; end

      sig { params(arg0: T.nilable(Float)).returns(T.nilable(Float)) }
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

    sig { params(kwargs: T.untyped).returns(EnumFlags) }
    def with(**kwargs); end

    sig { returns(T::Boolean) }
    attr_reader :flag

    sig { returns(T.nilable(Float)) }
    attr_reader :ratio

    sig { returns(T.nilable(String)) }
    attr_reader :name
  end
end
