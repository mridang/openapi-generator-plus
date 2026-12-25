# typed: true

module Petstore::Client::Models
  class EdgeCases < Dry::Struct
    class PhaseEnum
      IN_STOCK = T.let(T.unsafe(nil), String)
      ON_HOLD = T.let(T.unsafe(nil), String)
      OUT_OF_STOCK = T.let(T.unsafe(nil), String)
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

    sig { params(kwargs: T.untyped).returns(EdgeCases) }
    def with(**kwargs); end

    sig { returns(T.untyped) }
    attr_reader :free_form_any

    sig { returns(T.nilable(String)) }
    attr_reader :favorite_color

    sig { returns(T.nilable(String)) }
    attr_reader :permissions_note

    sig { returns(T.nilable(T::Boolean)) }
    attr_reader :and

    sig { returns(T.nilable(T::Boolean)) }
    attr_reader :or

    sig { returns(T.nilable(T::Boolean)) }
    attr_reader :not

    sig { returns(T.nilable(String)) }
    attr_reader :_class

    sig { returns(T.nilable(String)) }
    attr_reader :return

    sig { returns(T.nilable(ISO8601::Duration)) }
    attr_reader :retry_after

    sig { returns(T.nilable(Time)) }
    attr_reader :expires_at

    sig { returns(T.nilable(T::Boolean)) }
    attr_reader :n2fa

    sig { returns(T.nilable(String)) }
    attr_reader :separator

    sig { returns(T.nilable(String)) }
    attr_reader :null

    sig { returns(T.nilable(T::Boolean)) }
    attr_reader :_true

    sig { returns(T.nilable(T::Boolean)) }
    attr_reader :_false

    sig { returns(T.nilable(Error)) }
    attr_reader :last_error

    sig { returns(T.nilable(Result)) }
    attr_reader :outcome

    sig { returns(T.nilable(Tod::TimeOfDay)) }
    attr_reader :cutoff

    sig { returns(T.nilable(String)) }
    attr_reader :phase

    sig { returns(T.nilable(String)) }
    attr_reader :slug
  end
end
