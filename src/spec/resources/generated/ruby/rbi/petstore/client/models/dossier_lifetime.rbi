# typed: true

module Petstore::Client::Models
  class DossierLifetime < Dry::Struct
    class ChannelsEnum
      PORTAL = T.let(T.unsafe(nil), String)
      EVENT = T.let(T.unsafe(nil), String)
      COURIER = T.let(T.unsafe(nil), String)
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

    sig { params(kwargs: T.untyped).returns(DossierLifetime) }
    def with(**kwargs); end

    sig { returns(T.nilable(DossierSeconds)) }
    attr_reader :seconds

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :channels
  end
end
