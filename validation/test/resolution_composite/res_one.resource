*** Settings ***
Library          Collections
Resource         res_two.resource

*** Variables ***
${RES_KIND}      Foo
&{KW_TABLE}      A=Target Keyword A    B=Target Keyword B    C=Target Keyword A

*** Keywords ***
Helper One
    [Arguments]    ${kind}    ${id}
    Log    ${kind}
    Helper Two    ${kind}    ${id}
