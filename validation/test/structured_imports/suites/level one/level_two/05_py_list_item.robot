*** Settings ***
Variables    ../../../data files/config.py
Resource    ../${FILES}[0]
*** Test Cases ***
05_py_list_item
    Shared Action
