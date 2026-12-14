*** Settings ***
Library          Collections

*** Variables ***
&{BIG}      k1=v1    k2=v2    k3=v3    k4=v4    k5=v5    k6=v6    k7=v7    k8=v8
&{SMALL}    k1=v1    k2=v2

*** Test Cases ***
L1 Prologue Helper In Loop
    FOR    ${i}    IN RANGE    30
        Prologue    ${BIG}
    END
    Log    after

L2 Prologue Helper In Loop Twin
    FOR    ${i}    IN RANGE    30
        Prologue    ${BIG}
    END
    Log    after

L3 Prologue Helper Once Control
    Prologue    ${SMALL}
    Log    after

*** Keywords ***
Prologue
    [Arguments]    ${src}
    ${keys}=    Get Dictionary Keys    ${src}
    ${hit}=    Get Matches    ${keys}    k*
    ${vals}=    Get Dictionary Values    ${src}
    ${hit2}=    Get Matches    ${vals}    v*
    ${items}=    Get Dictionary Items    ${src}
    ${uniq}=    Remove Duplicates    ${hit}
