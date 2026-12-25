# typed: true

module Petstore::Client::Models
  class TicketSettings < Dry::Struct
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

    sig { params(kwargs: T.untyped).returns(TicketSettings) }
    def with(**kwargs); end

    sig { returns(T.nilable(SubmitTicketOptionsModel)) }
    attr_reader :options

    sig { returns(T.nilable(GetStagingPetInfoServerModel)) }
    attr_reader :server

    sig { returns(T.nilable(TicketSettingsPace)) }
    attr_reader :pace

    sig { returns(T.nilable(TicketProof)) }
    attr_reader :proof
  end
end
