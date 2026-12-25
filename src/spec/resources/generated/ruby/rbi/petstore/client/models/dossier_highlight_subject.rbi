# typed: true

module Petstore::Client::Models
  module DossierHighlightSubject
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(DossierLetter)) }
    def self.as_dossier_letter(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.dossier_letter_variant?(arg0); end

    sig { params(arg0: DossierLetter).returns(DossierLetter) }
    def self.from_dossier_letter(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(DossierParcel)) }
    def self.as_dossier_parcel(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.dossier_parcel_variant?(arg0); end

    sig { params(arg0: DossierParcel).returns(DossierParcel) }
    def self.from_dossier_parcel(arg0); end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end
