# typed: true

module Petstore::Client::Models
  class Adoption < Dry::Struct
    class StatusEnum
      PENDING = T.let(T.unsafe(nil), String)
      APPROVED = T.let(T.unsafe(nil), String)
      REJECTED = T.let(T.unsafe(nil), String)
      VALUES = T.let(T.unsafe(nil), T::Array[String])

      sig { returns(T::Array[String]) }
      def self.all_vars; end

      sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
      def self.validate!(arg0); end
    end

    class ClassEnum
      ECONOMY = T.let(T.unsafe(nil), String)
      BUSINESS = T.let(T.unsafe(nil), String)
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

    sig { params(kwargs: T.untyped).returns(Adoption) }
    def with(**kwargs); end

    sig { returns(String) }
    attr_reader :id

    sig { returns(Integer) }
    attr_reader :pet_id

    sig { returns(Time) }
    attr_reader :adopted_at

    sig { returns(T::Boolean) }
    attr_reader :home_visit

    sig { returns(String) }
    attr_reader :status

    sig { returns(T.nilable(BigDecimal)) }
    attr_reader :fee_usd

    sig { returns(T.nilable(String)) }
    attr_reader :coverage

    sig { returns(T.nilable(String)) }
    attr_reader :object

    sig { returns(T.nilable(String)) }
    attr_reader :type

    sig { returns(T.nilable(String)) }
    attr_reader :_class
  end
end
