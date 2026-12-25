# typed: true

module Petstore::Client::Models
  class Workspace < Dry::Struct
    class OutcomeEnum
      RESERVED_NAME = T.let(T.unsafe(nil), String)
      INVALID_PROFILE = T.let(T.unsafe(nil), String)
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

    sig { params(kwargs: T.untyped).returns(Workspace) }
    def with(**kwargs); end

    sig { returns(T.nilable(String)) }
    attr_reader :accept

    sig { returns(T.nilable(File)) }
    attr_reader :attachment

    sig { returns(T.nilable(Thread)) }
    attr_reader :worker

    sig { returns(T.nilable(Environment)) }
    attr_reader :stage

    sig { returns(T.nilable(Default)) }
    attr_reader :fallback

    sig { returns(T.nilable(WorkspaceChannels)) }
    attr_reader :channels

    sig { returns(T.nilable(T::Range[T.untyped])) }
    attr_reader :span

    sig { returns(T.nilable(Network)) }
    attr_reader :route

    sig { returns(T.nilable(ParcelList)) }
    attr_reader :parcels

    sig { returns(T.nilable(ParcelSeal)) }
    attr_reader :seal

    sig { returns(T.nilable(Runtime)) }
    attr_reader :engine

    sig { returns(T.nilable(Platform)) }
    attr_reader :host

    sig { returns(T.nilable(IPAM)) }
    attr_reader :ipam

    sig { returns(T.nilable(String)) }
    attr_reader :outcome
  end
end
