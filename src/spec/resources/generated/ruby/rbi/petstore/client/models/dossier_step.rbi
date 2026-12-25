# typed: true

module Petstore::Client::Models
  class DossierStep < Dry::Struct
    class EffectEnum
      ATTACH = T.let(T.unsafe(nil), String)
      DETACH = T.let(T.unsafe(nil), String)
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

    sig { params(kwargs: T.untyped).returns(DossierStep) }
    def with(**kwargs); end

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :outputs

    sig { returns(T.nilable(DossierStepGate)) }
    attr_reader :gate

    sig { returns(T.nilable(String)) }
    attr_reader :effect

    sig { returns(T.nilable(String)) }
    attr_reader :kind

    sig { returns(T.nilable(DossierVerdict)) }
    attr_reader :verdict

    sig { returns(T.nilable(String)) }
    attr_reader :phase

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :labels

    sig { returns(T.nilable(String)) }
    attr_reader :mode

    sig { returns(T.nilable(DossierTag)) }
    attr_reader :tag
  end
end
