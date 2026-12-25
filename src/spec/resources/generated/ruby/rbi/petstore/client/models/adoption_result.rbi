# typed: true

module Petstore::Client::Models
  module AdoptionResult
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(ApprovedAdoption)) }
    def self.as_approved_adoption(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.approved_adoption_variant?(arg0); end

    sig { params(arg0: ApprovedAdoption).returns(ApprovedAdoption) }
    def self.from_approved_adoption(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(RejectedAdoption)) }
    def self.as_rejected_adoption(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.rejected_adoption_variant?(arg0); end

    sig { params(arg0: RejectedAdoption).returns(RejectedAdoption) }
    def self.from_rejected_adoption(arg0); end

    sig { returns(Symbol) }
    def self.openapi_discriminator_name; end

    sig { returns(T::Hash[String, Symbol]) }
    def self.openapi_discriminator_mapping; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end
