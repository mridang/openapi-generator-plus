# typed: true

module Petstore::Client::Models
  class SetPetPreferencesRequest < Dry::Struct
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

    sig { params(kwargs: T.untyped).returns(SetPetPreferencesRequest) }
    def with(**kwargs); end

    sig { returns(String) }
    attr_reader :nickname

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :tags

    sig { returns(T.nilable(String)) }
    attr_reader :note

    sig { returns(T.nilable(Date)) }
    attr_reader :renewal_date

    sig { returns(T.nilable(Time)) }
    attr_reader :reminder

    sig { returns(T.nilable(Integer)) }
    attr_reader :interval_days

    sig { returns(T.nilable(Float)) }
    attr_reader :ratio

    sig { returns(T.nilable(T::Boolean)) }
    attr_reader :urgent

    sig { returns(T.nilable(ISO8601::Duration)) }
    attr_reader :snooze

    sig { returns(T.nilable(String)) }
    attr_reader :route

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :aliases

    sig { returns(T.nilable(T::Hash[String, Integer])) }
    attr_reader :limits

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :labels
  end
end
