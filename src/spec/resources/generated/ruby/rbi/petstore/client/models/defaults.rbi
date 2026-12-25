# typed: true

module Petstore::Client::Models
  class Defaults < Dry::Struct
    class ModeEnum
      LOW = T.let(T.unsafe(nil), String)
      MEDIUM = T.let(T.unsafe(nil), String)
      HIGH = T.let(T.unsafe(nil), String)
      VALUES = T.let(T.unsafe(nil), T::Array[String])

      sig { returns(T::Array[String]) }
      def self.all_vars; end

      sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
      def self.validate!(arg0); end
    end

    class ModesEnum
      LOW = T.let(T.unsafe(nil), String)
      MEDIUM = T.let(T.unsafe(nil), String)
      HIGH = T.let(T.unsafe(nil), String)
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

    sig { params(kwargs: T.untyped).returns(Defaults) }
    def with(**kwargs); end

    sig { returns(T.nilable(Integer)) }
    attr_reader :retries

    sig { returns(T.nilable(String)) }
    attr_reader :mode

    sig { returns(T.nilable(String)) }
    attr_reader :label

    sig { returns(T.nilable(String)) }
    attr_reader :greeting

    sig { returns(T.nilable(String)) }
    attr_reader :swatch

    sig { returns(T.nilable(BigDecimal)) }
    attr_reader :ratio

    sig { returns(T.nilable(Float)) }
    attr_reader :scale

    sig { returns(T.nilable(Float)) }
    attr_reader :weight

    sig { returns(T.nilable(Integer)) }
    attr_reader :ceiling

    sig { returns(T.nilable(T::Boolean)) }
    attr_reader :enabled

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :tags

    sig { returns(T.nilable(T::Hash[String, Integer])) }
    attr_reader :limits

    sig { returns(T.nilable(Date)) }
    attr_reader :since

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :swatches

    sig { returns(T.nilable(T::Array[Date])) }
    attr_reader :dates

    sig { returns(T.nilable(T::Array[Time])) }
    attr_reader :stamps

    sig { returns(T.nilable(T::Array[Category])) }
    attr_reader :categories

    sig { returns(T.nilable(T::Array[String])) }
    attr_reader :modes

    sig { returns(T.nilable(T::Array[BigDecimal])) }
    attr_reader :amounts

    sig { returns(T.nilable(DefaultsMeasure)) }
    attr_reader :measure

    sig { returns(T.nilable(T::Array[ReadingLevel])) }
    attr_reader :readings
  end
end
