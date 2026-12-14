*** Settings ***
Library          Collections
Library          OperatingSystem
Resource         common.resource
Resource         closure_019.resource

*** Keywords ***
Closure Entry 009
    [Arguments]    ${value}
    Closure Step 009 00    ${value}
    Closure Step 009 01    ${value}
    Closure Step 009 02    ${value}
    Closure Step 009 03    ${value}
    Closure Step 009 04    ${value}
    Closure Step 009 05    ${value}
    Closure Step 009 06    ${value}
    Closure Step 009 07    ${value}
    Closure Step 009 08    ${value}
    Closure Step 009 09    ${value}

Closure Step 009 00
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 009 01
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 009 02
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 009 03
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 009 04
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))

Closure Step 009 05
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 009 06
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 009 07
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 009 08
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))

Closure Step 009 09
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))

