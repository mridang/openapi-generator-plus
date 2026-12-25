# typed: true

module Petstore::Client::Models
  module TicketProof
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(TicketKeyProof)) }
    def self.as_ticket_key_proof(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.ticket_key_proof_variant?(arg0); end

    sig { params(arg0: TicketKeyProof).returns(TicketKeyProof) }
    def self.from_ticket_key_proof(arg0); end

    sig { returns(Symbol) }
    def self.openapi_discriminator_name; end

    sig { returns(T::Hash[String, Symbol]) }
    def self.openapi_discriminator_mapping; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end
