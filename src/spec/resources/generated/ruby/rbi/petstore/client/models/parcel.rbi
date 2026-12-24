# typed: true

module Petstore::Client::Models
  module Parcel
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(Letter)) }
    def self.as_letter(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.letter_variant?(arg0); end

    sig { params(arg0: Letter).returns(Letter) }
    def self.from_letter(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(Packet)) }
    def self.as_packet(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.packet_variant?(arg0); end

    sig { params(arg0: Packet).returns(Packet) }
    def self.from_packet(arg0); end

    sig { returns(Symbol) }
    def self.openapi_discriminator_name; end

    sig { returns(T::Hash[String, Symbol]) }
    def self.openapi_discriminator_mapping; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end
