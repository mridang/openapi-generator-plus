# typed: true

module Petstore::Client::Models
  class FormatDefaults < Dry::Struct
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

    sig { params(kwargs: T.untyped).returns(FormatDefaults) }
    def with(**kwargs); end

    sig { returns(T.nilable(String)) }
    attr_reader :identifier

    sig { returns(T.nilable(String)) }
    attr_reader :homepage

    sig { returns(T.nilable(Tod::TimeOfDay)) }
    attr_reader :alarm

    sig { returns(T.nilable(ISO8601::Duration)) }
    attr_reader :interval

    sig { returns(T.nilable(String)) }
    attr_reader :token

    sig { returns(T.nilable(IPAddr)) }
    attr_reader :gateway

    sig { returns(T.nilable(IPAddr)) }
    attr_reader :relay

    sig { returns(T.nilable(BigDecimal)) }
    attr_reader :fee

    sig { returns(T.nilable(BigDecimal)) }
    attr_reader :total

    sig { returns(T.nilable(Date)) }
    attr_reader :created_on

    sig { returns(T.nilable(Time)) }
    attr_reader :created_at
  end
end
