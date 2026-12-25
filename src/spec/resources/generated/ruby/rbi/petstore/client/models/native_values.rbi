# typed: true

module Petstore::Client::Models
  class NativeValues < Dry::Struct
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

    sig { params(kwargs: T.untyped).returns(NativeValues) }
    def with(**kwargs); end

    sig { returns(T.nilable(IPAddr)) }
    attr_reader :address4

    sig { returns(T.nilable(IPAddr)) }
    attr_reader :address6

    sig { returns(T.nilable(T::Array[IPAddr])) }
    attr_reader :addresses

    sig { returns(T.nilable(String)) }
    attr_reader :homepage

    sig { returns(T.nilable(BigDecimal)) }
    attr_reader :amount

    sig { returns(T.nilable(T::Array[BigDecimal])) }
    attr_reader :amounts

    sig { returns(T.nilable(BigDecimal)) }
    attr_reader :ledger

    sig { returns(T.nilable(ISO8601::Duration)) }
    attr_reader :wait

    sig { returns(T.nilable(Date)) }
    attr_reader :since

    sig { returns(T.nilable(String)) }
    attr_reader :host

    sig { returns(T.nilable(String)) }
    attr_reader :contact
  end
end
