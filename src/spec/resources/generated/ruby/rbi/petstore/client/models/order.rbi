# typed: true

module Petstore::Client::Models
  class Order < Dry::Struct
    class StatusEnum
      PLACED = T.let(T.unsafe(nil), String)
      APPROVED = T.let(T.unsafe(nil), String)
      DELIVERED = T.let(T.unsafe(nil), String)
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

    sig { params(kwargs: T.untyped).returns(Order) }
    def with(**kwargs); end

    sig { returns(T.nilable(Integer)) }
    attr_reader :id

    sig { returns(T.nilable(Integer)) }
    attr_reader :pet_id

    sig { returns(T.nilable(Integer)) }
    attr_reader :quantity

    sig { returns(T.nilable(String)) }
    attr_reader :tracking_id

    sig { returns(T.nilable(Time)) }
    attr_reader :ship_date

    sig { returns(T.nilable(String)) }
    attr_reader :status

    sig { returns(T.nilable(T::Boolean)) }
    attr_reader :complete
  end
end
