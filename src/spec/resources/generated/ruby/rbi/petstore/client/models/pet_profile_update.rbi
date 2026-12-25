# typed: true

module Petstore::Client::Models
  class PetProfileUpdate < Dry::Struct
    class TemperamentEnum
      CALM = T.let(T.unsafe(nil), String)
      PLAYFUL = T.let(T.unsafe(nil), String)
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
    THREE_STATE = T.let(T.unsafe(nil), T::Hash[Symbol, T::Boolean])
    PASSWORD_ATTRIBUTES = T.let(T.unsafe(nil), T::Hash[Symbol, T::Boolean])

    sig { returns(String) }
    def inspect; end

    sig { returns(String) }
    def to_s; end

    sig { params(kwargs: T.untyped).returns(PetProfileUpdate) }
    def with(**kwargs); end

    sig { returns(T.nilable(String)) }
    attr_reader :nickname

    sig { returns(T.nilable(Float)) }
    attr_reader :weight

    sig { returns(T.nilable(Date)) }
    attr_reader :birthday

    sig { returns(T.nilable(Time)) }
    attr_reader :checked_at

    sig { returns(T.nilable(String)) }
    attr_reader :temperament

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :aliases

    sig { returns(T.nilable(::Petstore::Client::SecretString)) }
    attr_reader :access_code

    sig { returns(T.nilable(String)) }
    attr_reader :tracker_id

    sig { returns(T.nilable(BigDecimal)) }
    attr_reader :insured_for

    sig { returns(T.nilable(ISO8601::Duration)) }
    attr_reader :walk_time

    sig { returns(T.nilable(String)) }
    attr_reader :paw_print

    sig { returns(T.nilable(String)) }
    attr_reader :motto

    sig { returns(T.nilable(PetKeeperUpdate)) }
    attr_reader :keeper

    sig { returns(T.nilable(T::Boolean)) }
    attr_reader :listed

    sig { returns(T.nilable(PetTreatUpdate)) }
    attr_reader :treat

    sig { returns(T.untyped) }
    attr_reader :notes

    sig { returns(T.nilable(PetKennelUpdate)) }
    attr_reader :kennel
  end
end
