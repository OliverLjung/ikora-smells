*** Settings ***
Library          Collections
Library          OperatingSystem
Resource         common.resource

*** Keywords ***
Closure Entry 015
    [Arguments]    ${value}
    Closure Step 015 00    ${value}
    Closure Step 015 01    ${value}
    Closure Step 015 02    ${value}
    Closure Step 015 03    ${value}
    Closure Step 015 04    ${value}
    Closure Step 015 05    ${value}
    Closure Step 015 06    ${value}
    Closure Step 015 07    ${value}
    Closure Step 015 08    ${value}
    Closure Step 015 09    ${value}

Closure Step 015 00
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))

Closure Step 015 01
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 015 02
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

Closure Step 015 03
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))

Closure Step 015 04
    [Arguments]    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 015 05
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 015 06
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 015 07
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 015 08
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}

Closure Step 015 09
    [Arguments]    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${value}
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback
    Run Keyword And Ignore Error    Evaluate    len(str($value))
    Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    ${value}    fallback

