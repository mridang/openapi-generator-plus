# typed: true

module Petstore::Client::Models
  class DocumentShapes < Dry::Struct
    class SignersEnum
      EMAIL = T.let(T.unsafe(nil), String)
      VALUES = T.let(T.unsafe(nil), T::Array[String])

      sig { returns(T::Array[String]) }
      def self.all_vars; end

      sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
      def self.validate!(arg0); end
    end

    class ModeEnum
      ON = T.let(T.unsafe(nil), String)
      OFF = T.let(T.unsafe(nil), String)
      VALUES = T.let(T.unsafe(nil), T::Array[String])

      sig { returns(T::Array[String]) }
      def self.all_vars; end

      sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
      def self.validate!(arg0); end
    end

    class DirectionEnum
      ASC = T.let(T.unsafe(nil), String)
      DESC = T.let(T.unsafe(nil), String)
      ASC2 = T.let(T.unsafe(nil), String)
      DESC2 = T.let(T.unsafe(nil), String)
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

    sig { params(kwargs: T.untyped).returns(DocumentShapes) }
    def with(**kwargs); end

    sig { returns(T.nilable(T::Array[T::Array[String]])) }
    attr_reader :signers

    sig { returns(T.nilable(String)) }
    attr_reader :mode

    sig { returns(T.nilable(String)) }
    attr_reader :validation

    sig { returns(T.nilable(String)) }
    attr_reader :direction
  end
end
